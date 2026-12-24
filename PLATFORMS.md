# Platforms / 运行端说明

Current version / 当前版本: **2.1.0**

This repository (`zelda-notes-offline-nx2`) is the **main project**. It contains **two** runnable targets and deliberately does **not** contain the **OpenWrt router** fork.

本仓库（`zelda-notes-offline-nx2`）是**主项目**，只包含**两个**可运行端；**OpenWrt 路由器端是独立的 fork 项目，不在本仓库中**。

## At a glance / 三端一览

| | PC / desktop | Android phone | OpenWrt router |
|---|---|---|---|
| **In this repository?** | ✅ Yes, included | ✅ Yes, included | ❌ No — separate fork project |
| **Folder** | `server/`, `dns/`, `tools/`, `spec/`, `start-*.ps1` | [`android/`](android/README.md) | Its own fork repository |
| **Runtime** | Python 3.11 server + Python 90DNS on a PC | Native Kotlin app (no Python, no Termux, no chroot) | Depends on the fork |
| **Where the server runs** | PC on the same LAN | The rooted phone itself | OpenWrt router |
| **Root / privileges** | Not root, but needs administrator once for firewall and binds ports 53/80 directly | **Root is mandatory** (Magisk / KernelSU / SuperSU); `su` is used only for iptables port redirection | See the fork |
| **Ports on the LAN side** | DNS UDP/TCP 53, connectivity test TCP 80, gRPC 6677, HTTP 6678 | gRPC 6677, HTTP 6678; phone listens on 15553/15580 and uses iptables NAT to redirect 53→15553 and 80→15580 | See the fork |
| **Switch DNS setting** | `<PC-IP>` | `<phone-IP>` | `<router-IP>` (see the fork) |
| **Web panel** | `http://<PC-IP>:6678/` in any phone/PC browser | Built-in **Panel** tab (`http://127.0.0.1:6678/`), also reachable at `http://<phone-IP>:6678/` | See the fork |
| **v2.1.0 release artifact** | Source code archive | `ZeldaNotesOffline-v2.1.0-universal-root.apk` (+ source) | Released by its own fork |
| **Directory README** | [README.md](README.md) / [README.zh-CN.md](README.zh-CN.md) | [android/README.md](android/README.md) | That fork's README |

## Which one do you want? / 怎么选

- **PC / desktop** — the reference implementation. Best for development, NUP patching tools, debugging protocol traffic, or when a computer is already on next to the console. Start with `.\start-all.ps1`; set the Switch DNS to the PC IP. See the "Running" section in the main README.
- **Android phone** — an all-in-one pocket server. Install `android/dist/ZeldaNotesOffline-v2.1.0-universal-root.apk` (also attached to GitHub Releases), grant root, start the service, and set the Switch DNS to the phone IP. UI defaults to **English**, with **简体中文** selectable in **Settings → App language**. See [android/README.md](android/README.md).
- **OpenWrt router** — maintained in a **separate fork project**. It is intentionally not vendored into this repository, not built here, and is **not** part of this repository's source tree or v2.1.0 release assets. Use that fork's own README, source and releases.

## Repository layout / 主项目目录

```text
zelda-notes-offline-nx2/                     (repository root = this folder)
├─ README.md / README.zh-CN.md               main entry, PC + platform overview
├─ PLATFORMS.md                              this file: PC vs Android vs OpenWrt
├─ VERSION                                   2.1.0
├─ server/, dns/, tools/, spec/, docs/       PC implementation (Python)
├─ start-all.ps1, start-server.ps1,
│  start-dns.ps1, lan-ip.ps1, add-firewall.ps1   PC launchers (Windows)
└─ android/                                  Android phone implementation (native Kotlin)
   ├─ app/                                    Android UI, foreground service, root redirect
   ├─ server-core/                            gRPC / HTTP / 90DNS / SQLite protocol core
   ├─ dev-harness/                            JVM test harness
   ├─ docs/screenshots/                       rendered Android UI screenshots
   ├─ dist/ZeldaNotesOffline-v2.1.0-universal-root.apk
   └─ README.md                               Android-specific build/use/verification notes
```

The OpenWrt router fork is **not** a directory in this tree. Nothing under `android/` is used by the PC server, and the PC Python code is not bundled in the Android APK (the Android app embeds its own Kotlin server and static web assets).

## Notes on ports / 端口说明

- **PC**: `server/zelda_notes_server.py` listens on gRPC 6677 and HTTP 6678; `dns/zelda_dns.py` listens on UDP/TCP 53 and the connectivity-test HTTP 80. Allow them in the firewall once (`add-firewall.ps1`).
- **Android**: the single app process listens on 6677 (gRPC), 6678 (HTTP), 15553 (DNS) and 15580 (connectivity test). Root is used only to add the isolated `ZELDA_NOTES` iptables NAT chain that redirects packets addressed to the phone's own IP: UDP/TCP 53 → 15553 and TCP 80 → 15580. The chain is removed when the service stops.
- **OpenWrt**: see the separate fork's documentation; its port setup is not described or maintained here.
