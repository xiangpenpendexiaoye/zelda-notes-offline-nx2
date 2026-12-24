# zelda-notes-offline-nx2

**A self-hosted, offline replacement server and responsive phone web UI for Zelda Notes in The Legend of Zelda: Ocarina of Time (Nintendo Switch 2).**

**English** ｜ [简体中文](README.zh-CN.md)

> ⚠️ Unofficial project, not affiliated with Nintendo. This repository contains no game ROM, keys, or patched NUP; build the patched NUP yourself from a legally owned copy (the tools only modify files on your own machine).

---

## Platforms — PC, Android phone, OpenWrt router (v2.1.0)

This **main repository** ships **two** implementations. The **OpenWrt router** version is a **separate fork project and is not part of this repository**:

| Platform | Where in this repo | How it runs | Requirements |
|---|---|---|---|
| **PC / desktop** | `server/`, `dns/`, `tools/`, `spec/`, `start-*.ps1` | Python server + strict 90DNS on a PC; any phone/PC browser opens the panel | Windows + Python 3.11; administrator/firewall once; Switch DNS = **PC IP** |
| **Android phone** | [`android/`](android/README.md) | Native Kotlin app; phone is the whole server | **Root required** (Magisk / KernelSU / SuperSU); Switch DNS = **phone IP** |
| **OpenWrt router** | ❌ not in this repo (separate fork) | Router-side port maintained in its own fork repository | See that fork's README and releases |

- **v2.1.0 release**: source code archive + [`android/dist/ZeldaNotesOffline-v2.1.0-universal-root.apk`](android/dist/ZeldaNotesOffline-v2.1.0-universal-root.apk). The APK is the **Android phone** app only; the PC version runs from the Python source in this repository.
- **Android UI**: default **English**, switchable to **简体中文** in **Settings → App language**; built-in panel follows the same setting. See [android/README.md](android/README.md).
- **Full three-platform matrix and directory layout**: [PLATFORMS.md](PLATFORMS.md).

---

## Overview

`zelda-notes-offline-nx2` is an unofficial local server and responsive phone web UI for **The Legend of Zelda: Ocarina of Time (Nintendo Switch 2)**'s built-in Zelda Notes. The description below covers the **PC / desktop** implementation; the **Android phone** app is in [`android/`](android/README.md) and the **OpenWrt router** port is a separate fork. Two small static `exefs` patches redirect the game's NPLN traffic to a PC on your LAN:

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

### Android phone app (in this repository)

[`android/`](android/README.md) is a complete native Kotlin port for the phone itself: a root-verified foreground service, gRPC(h2c) over OkHttp, HTTP panel, strict 90DNS, SQLite persistence, iptables 53/80 redirect, and a 6-step startup progress UI. It needs no PC, no Termux, and no Python. The UI defaults to **English** and can be switched to **简体中文** in Settings.

| Android · Home (English) | Android · Settings → App language | Android · Running (简体中文) |
|---|---|---|
| <img src="android/docs/screenshots/home_running.png" width="210"> | <img src="android/docs/screenshots/settings.png" width="210"> | <img src="android/docs/screenshots/home_running_zh.png" width="210"> |

- APK: [`android/dist/ZeldaNotesOffline-v2.1.0-universal-root.apk`](android/dist/ZeldaNotesOffline-v2.1.0-universal-root.apk) (also attached to GitHub Releases)
- Build, use, verification and limitations: [android/README.md](android/README.md)
- **OpenWrt router**: separate fork project, **not in this repository** — see [PLATFORMS.md](PLATFORMS.md).

## Screenshots

| Home | Map · World overview (default) | Map · Collectible Atlas | Map · Live map |
|---|---|---|---|
| <img src="docs/screenshots/home-en.png" width="230"> | <img src="docs/screenshots/map-world-en.png" width="230"> | <img src="docs/screenshots/map-atlas-en.png" width="230"> | <img src="docs/screenshots/map-live-en.png" width="230"> |

| Hall of Fallen Foes | Threads of Time+ | Wide landscape: map left, content right |
|---|---|---|
| <img src="docs/screenshots/hall-en.png" width="230"> | <img src="docs/screenshots/threads-en.png" width="230"> | <img src="docs/screenshots/map-desktop-en.png" width="480"> |

*Screenshots from the local phone page, English UI (mobile 430×932@2x; wide desktop 1440×900). The UI language follows the browser and can be switched in App Settings.*

## Features

- **Home / visual**: 11 official-style entries (Titles, Map, Gossip Quests, Hall of Fallen Foes, Today's Record, My Play Data, Global Play Data, Photo Studio, Threads of Time+, amiibo, Play Ocarina, Ocarina of Time Quiz, Play History, App Settings), responsive full-screen layout, wide-landscape map page with a two-column layout (map left, details right), Chinese/English UI, `notes` background and Ocarina of Time logo.
- **Map → World overview (default tab)**: one Ocarina Atlas parchment world map (`server/static/atlas/hyrule-full.webp`) covered by a Canvas fog of war; regions unlock when visited or when a collectible is found there (a dungeon also reveals its surrounding area); unlocked pins and labels stay clickable, and the selected-region card shows its intro / completion plus a jump to the Collectible Atlas.
- **Map → Collectible Atlas**: 32 areas / 60 Ocarina Atlas SVG maps / 184 collectibles; zh/en names, descriptions, requirements; category, age and **uncollected-only** filters; live player arrow and trail overlaid when the viewed area/floor matches the game; floor chips; manual collected marks, complete Gold Skulltula and heart-piece bit -> atlas-pin maps (`server/static/atlas/gs_bits.json`, `server/static/atlas/heart_pieces_bits.json`), and experimental auto-learning for other flag groups.
- **Map → Live map**: real-time stage, XYZ, facing compass, vector map, player arrow, trail, area completion, visited-stage history, per-area floor selection, no full-page re-render every second (Canvas-only updates).
- **Hall of Fallen Foes**: full 128-bit `defeated_enemy` grid with monster portraits, names and descriptions from the game's own `ActorMsg/Enemy.msbt` (EN / zh-CN), best time, medals, records and rankings; defeated entries light up their portrait, others stay dimmed.
- **Today's Record / My Play Data / Global Play Data / Photo Studio / Threads of Time+ / amiibo / Play Ocarina / Quiz / Play History / App Settings**.
- **Protocol / server**: NPLN Auth, Appconfig, Messaging (map sync + `update_save_data_flags`), Ugcstore, Leaderboard; HTTP `/prepo`, `/upload`, `/api/full`, `/api/db`, `/api/photos`, `/api/collectible-map`; SQLite persistence (`kv`, `events`, `trail`, `stages`, `flags_snapshots`, `flag_changes`, `collectible_map`).
- **Auto-collect learning (experimental)**: `flag_changes` records the stage/age/position when a flag bit changes; the phone page projects that position through the same map projection, picks the nearest atlas pin (distance < 0.07 and clearly closer than the second candidate), and stores `(group, bit) → item_id` in `collectible_map`. Currently only `soft_soil`; Gold Skulltula and heart pieces now use the complete static bit maps instead.

## Supported game version & checksums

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

Intermediate NSO SHA-256 values (verify your patched stage before writing it into the NUP):

| File | Size | SHA-256 |
|---|---:|---|
| `work/main_pkg1.1.1.nso` (original exefs/main) | 29,953,289 | `7db9ddfda088c22d219ef13496decd7077c68cd67d4b37f53f4ac46a082768f2` |
| `work/main_pkg1.1.1.g2.nso` (patched) | 28,549,632 | `e72c9b736ed82ad0801189a2c62f3a24445ef096097c59563bb43b8a6145924c` |
| `work/sdk_pkg1.1.1.nso` (original exefs/sdk) | 7,833,714 | `3ae3cd4cf340d72bdaba9e6f66016a74c1eae13737a5f7299375ed6654b9b1c5` |
| `work/sdk_pkg1.1.1.final.nso` (account + time gates patched) | 7,833,714 | `0a045f60cefc9eda6fa6dbf3d135d5672c8df142a0c08af32b36f7a81db2a11f` |

## How to patch the NUP

Requirements: Windows, Python 3.11, an original `...v131072.nup`, and `pip install grpcio msgpack keystone-engine` (keystone-engine is only needed for re-patching).

**0. Set variables (PowerShell, inside the `zelda-notes` folder)**

```powershell
$NUP = "..\The Legend of Zelda Ocarina of Time [0400486024DEC000][v131072].nup"
$G2  = "..\The Legend of Zelda Ocarina of Time [0400486024DEC000][v131072].g2.nup"
```

**1. Extract `exefs/main` and `exefs/sdk` from the original NUP** (pkg 1)

```powershell
python tools\nup_tool.py extract $NUP 1 exefs/main work\main_pkg1.1.1.nso
python tools\nup_tool.py extract $NUP 1 exefs/sdk  work\sdk_pkg1.1.1.nso
```

**2. Copy the original NUP as the target** (never modify the original)

```powershell
Copy-Item $NUP $G2
```

**3. Patch `exefs/main`** — the two patches in `spec/g2-patch.json`:

- `data+0x4E5761`: `0x01 -> 0x00`, disable the NPLN "use TLS" global;
- `ro+0x10DBED`: NPLN endpoint template `%s.%s%s.t.npln.srv.nintendo.net:443` -> `porter.local:6677` (same string slot, NUL padded).

```powershell
python tools\zbic_nso.py patch work\main_pkg1.1.1.nso spec\g2-patch.json -o work\main_pkg1.1.1.g2.nso
python tools\nup_tool.py replace $G2 1 exefs/main work\main_pkg1.1.1.g2.nso --apply
```

**4. Patch `exefs/sdk`** — the `nn::account` account gate and the `nn::time` network-clock gate:

- `sdk_account_patch.py`: bypass `EnsureNetworkServiceAccountAvailable` / IdToken checks and fake a local token (`local-zn-token-0001`) and account ID;
- `sdk_time_patch.py`: let `AsyncEnsureNetworkClockAvailabilityTask` finish immediately and point `StandardNetworkSystemClock::now` at the user clock.

```powershell
python tools\sdk_account_patch.py work\sdk_pkg1.1.1.nso -o work\sdk_pkg1.1.1.acct.nso
python tools\sdk_time_patch.py work\sdk_pkg1.1.1.acct.nso -o work\sdk_pkg1.1.1.final.nso
python tools\nup_tool.py replace $G2 1 exefs/sdk work\sdk_pkg1.1.1.final.nso --apply
```

`nup_tool.py replace --apply` updates the replaced file's SHA-256, the NUP TOC SHA-256 and the superblock; **replace one file at a time**, in the order above.

**5. Verify**

```powershell
(Get-FileHash $G2 -Algorithm SHA256).Hash
# expected: e11491a22bb74c2e8d94d9b857267c3a8c6df622ab8574a8e314d8cc00c5c3dc
```

If you have `nup_inspect.py --check` (switch-nup-repair tooling), run it on `.g2.nup` too. `python tools\nup_tool.py list $G2 1 exefs/` should list the expected internal paths.

**6. Install on the console**

1. Copy `.g2.nup` to the SD card; in **SeedSwap** Convert again -> Add to HOME (do not overwrite the original `.nup` directly).
2. Console: Internet Settings -> Current Network -> Change Settings -> DNS manual: primary = the PC running this project (the start script prints it), secondary empty or the same; **turn IPv6 off**; reconnect.
3. In game: set **Zelda Notes = Use** -> load a save.

## Running

```powershell
pip install -r server\requirements.txt      # grpcio, msgpack
.\start-all.ps1                            # starts the notes server + strict 90DNS
# or separately: .\start-server.ps1, .\start-dns.ps1
```

- **No hard-coded IP**: the scripts detect this PC's LAN IPv4 automatically (preferring an "Up" wired Ethernet adapter, then Wi-Fi) and print `phone page: http://<IP>:6678/`. Override it with `-Address <PC-IP>`, e.g. `.\start-all.ps1 -Address 192.168.0.50`.
- Run `.\add-firewall.ps1` once as administrator (or allow TCP 53/80/6677/6678 and UDP 53 on Private networks in Windows Firewall).
- Phone page: `http://<PC-IP>:6678/` (polls `/api/full` every second)
- API: `/api/full`, `/api/state`, `/api/db`, `/api/photos`, `/api/uploads/<id>`, `/api/docfile/<path>`
- Logs: `server/logs/server.out.log`, `dns/logs/dns.out.log`; data: `server/data/zelda_notes.db` (SQLite)
- More technical history / protocol details / SDK offset tables: [`docs/TECHNICAL-NOTES.md`](docs/TECHNICAL-NOTES.md)

1. Extract `exefs/main` and `exefs/sdk` from your original NUP (pkg 1) with `tools/nup_tool.py extract`.
2. Copy the original NUP to `...g2.nup` (never modify the original).
3. Apply `spec/g2-patch.json` to `exefs/main` with `tools/zbic_nso.py`:
   - `data+0x4E5761`: `0x01 → 0x00` (NPLN "use TLS" global);
   - `ro+0x10DBED`: endpoint template → `porter.local:6677`.
   Then `tools/nup_tool.py replace <g2.nup> 1 exefs/main work\main_pkg1.1.1.g2.nso --apply`.
4. Patch `exefs/sdk` with `tools/sdk_account_patch.py` (nn::account gate) and `tools/sdk_time_patch.py` (nn::time network clock gate), then `tools/nup_tool.py replace <g2.nup> 1 exefs/sdk work\sdk_pkg1.1.1.final.nso --apply`.
5. Verify the SHA-256 above (`e11491a2...`).
6. Copy `.g2.nup` to the SD card → **SeedSwap** → Convert → Add to HOME. Set console DNS manually to the PC IP (IPv6 off). In game set **Zelda Notes = Use**, load a save.


## Limitations

- Only OoT **1.1.1 (v131072), build `E0F3CCFAF50065AE`**; offsets break on game updates.
- No game files, no patched NUP, no keys included.
- **Known protocol / parsing gaps**:
  - `update_save_data_flags` is received completely (20 groups: 16 bitfields + 4 metadata; raw bytes kept). **Gold Skulltula and heart pieces are now fully decoded**: the 100 GS bits map to all 100 GS atlas pins (`server/static/atlas/gs_bits.json`), and the 36 heart-piece bits map to all 36 heart pins (`server/static/atlas/heart_pieces_bits.json`; order = NUP `MapParam.byml` CollectHeartAll + 4, tested on the partial save). Other groups still lack an official bit → collectible table (manual or heuristic; new bit changes only). The NUP patch did not cause this: original vs patched `exefs/main` differs by only 36 bytes (35-byte endpoint string + 1-byte TLS switch; `text` is identical).
  - `Ugcstore.GetDocument games/2/services/dailyReport/users/0000000000000001` is requested by the game but currently returns **404** — the local server has no `dailyReport` document (likely Today's Record / screenshot data), so that path is not implemented yet.
  - Unknown requests are logged to `events`: `appconfig ... (UNKNOWN)`, `GetDocument ... (MISSING -> 404)`, `http-404`, `not answered`, `game message`. If any appear, another endpoint or message is still unimplemented.
  - The Gold Skulltula bit order was recovered from a 100-entry 64-bit actor-hash table in 1.1.1 `main` rodata (`0x2C4230`–`0x2C4548`), then checked against Clawshot's GS census and the save's `Bool64bitKey` set. Ocarina Atlas (AGPL-3.0) and Ocarina Journal (GPL-3.0) remain useful references for the other collectibles.
- **Partial save-file parsing**: `slot_NN/progress.sav` uses the TotK-style game-data format (header + hash/type table + data region). Reading it confirmed the Gold Skulltula state: `PouchData.Item_Token_Gold.StockNum = 6` and six active `Bool64bitKey` entries matched the game's GS actor hashes. Gold Skulltulas and heart pieces are therefore automatic; the remaining categories are still manual / heuristic. Save-side mappings for heart containers, Great Fairies, magic beans, bottles and Fairy Thoughts are generated in `server/static/atlas/collectible_save_map.json` (awaiting save import):
  - auto-learning covers only `heart_pieces → heart`, `soft_soil → bean`, and only for **new** bit changes;
  - bits already set for those groups have no position history and must be ticked manually;
  - learning is heuristic and not guaranteed 100 % correct.
- Hall of Fallen Foes names/descriptions come from the order in the game's `ActorMsg/Enemy.msbt`; the bit-index ↔ naming mapping is best effort, not fully verified.
- **Upload (`/upload`)** from the game still fails because `IssueUploadUri` returns `https://` and this server is plain HTTP; phone `/api/photos` upload works.
- **PlayReport (`/prepo`)**: endpoint and parser exist, but the console's system-service prepo path is not intercepted yet.
- No Nintendo online features (Global Play Data is a local substitute; leaderboard is local only).
- amiibo NFC is unavailable; only virtual-amiibo appconfig is provided.
- UI assets under `server/static/assets/zeldanotes/` and `notes/` come from the project owner's material packs — check their rights before redistributing. Map/atlas data and the world map image are Ocarina Atlas (AGPL-3.0).
- Windows PowerShell scripts only; macOS/Linux untested. Phone and PC must be on the same LAN.
- `zbic` 1.0.1 level 3 fails on the 63 MB text segment; the tool falls back to level 6.
- Personal reverse-engineering project; no official test suite or CI.

## Acknowledgements

- **igoticecream**'s public `zelda_notes_demo.py` (Longshot PR #2543) — starting point for protocol probing.
- **Ocarina Atlas** (`antonioalvromero/Ocarina-Atlas`, AGPL-3.0) — `atlas.json`, 60 SVG maps, coordinate projection parameters, zh-CN translations. See `server/static/atlas/LICENSE-Ocarina-Atlas.txt`.
- **Clawshot** (`hiKareeem/Clawshot`, MIT) — Gold Skulltula census names/hashes used to build `server/static/atlas/gs_bits.json`. See `server/static/atlas/LICENSE-Clawshot-MIT.txt`.
- **Rekarina** (`hooxielooxie/Rekarina`, GPL-3.0) — notes on OoT's `progress.sav` game-data format and `Bool64bitKey` placements used for the save cross-check.
- **ZeldaCollection** (`zeldacollection.de`, fan guide) — Hall of Fallen Foes monster model images used locally for the Hall preview.
- **90dns** (upstream `gitlab.com/a/90dns`, GPL-2.0) — strict 90DNS data and approach. See `dns/90dns/upstream/LICENSE`.
- Everyone in the community who shared Zelda Notes captures, NUP structure details and OoT 1.1.1 memory/SDK offsets.
- Nintendo, for making *Ocarina of Time*. This project is unofficial and not affiliated with Nintendo; all trademarks belong to their respective owners.

---

[简体中文版 README](README.zh-CN.md)
