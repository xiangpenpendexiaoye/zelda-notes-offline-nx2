package com.zeldanotes.offline

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

class GuideActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        I18n.init(this)
        setTitle(I18n.s("Setup guide", "使用教程"))
        window.statusBarColor = Pal.FOREST_DEEP
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Pal.CREAM_BG)
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rGradient(intArrayOf(Pal.FOREST_DEEP, Pal.FOREST), 0f)
            setPadding(dpI(10f), dpI(10f), dpI(16f), dpI(10f))
        }
        val back = iconButton(R.drawable.ic_back, Pal.CREAM_TEXT, Pal.FOREST_DEEP, 40f, I18n.s("Back", "返回"))
        back.background = ripple(rRect(0x33FFFFFF, 20f))
        back.setOnClickListener { finish() }
        bar.addView(back)
        bar.addView(textView(I18n.s("Setup guide", "使用教程"), 19f, Pal.CREAM_TEXT, serif = true, bold = true),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dpI(8f) })
        root.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpI(58f)))

        val sv = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
            setBackgroundColor(Pal.CREAM_BG)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpI(16f), dpI(16f), dpI(16f), dpI(32f))
        }
        sv.addView(content, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(sv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        // intro
        val intro = card(26f).apply { setPadding(dpI(17f), dpI(17f), dpI(17f), dpI(17f)) }
        val introRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val logo = android.widget.ImageView(this).apply { setImageResource(R.drawable.logo_header) }
        introRow.addView(logo, LinearLayout.LayoutParams(dpI(58f), dpI(58f)))
        val icol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        icol.addView(textView(I18n.s("Connect your Switch 2 to this phone in 4 steps", "4 步把 Switch 2 连到手机"), 17f, Pal.INK, serif = true, bold = true))
        icol.addView(textView(I18n.s("Everything runs on the phone. No PC needed.", "服务全部在手机里运行，无需电脑"), 12f, Pal.INK_SOFT),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dpI(4f) })
        introRow.addView(icol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dpI(12f) })
        intro.addView(introRow)
        content.addView(intro, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dpI(16f) })

        content.addView(sectionTitle(I18n.s("Setup steps", "连接步骤")), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dpI(8f) })
        content.addView(stepCard(
            "1",
            I18n.s("Join the same LAN", "连接同一个局域网"),
            I18n.s(
                "Connect the Switch 2 and this phone to the same Wi-Fi. If you don't have a router, turn on the phone hotspot and let the Switch join it (some hotspots isolate clients; if it won't connect, try another network).",
                "让 Switch 2 与这台手机连接同一个 Wi-Fi。没有路由器时，也可以开启手机热点，让 Switch 连接手机热点（部分热点会开启客户端隔离，如连不上请换一种网络）。"
            )
        ), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dpI(10f) })
        content.addView(stepCard(
            "2",
            I18n.s("Start the local service", "启动本地服务"),
            I18n.s(
                "Go back to Home and tap the round power button. On the first start, allow the Magisk / SuperSU prompt. Wait for the progress bar to finish and for \"Service running\" to appear. The service will not start without root access.",
                "回到首页，点圆形电源按钮。首次启动会弹出 Magisk / SuperSU 授权提示，请选择「允许」。等待进度条走完并显示「服务运行中」。没有 Root 权限时服务不会启动。"
            )
        ), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dpI(10f) })

        val step3 = stepCard(
            "3",
            I18n.s("Set the Switch DNS", "设置 Switch 的 DNS"),
            I18n.s(
                "Switch: Internet Settings → Current Network → Change Settings → DNS Manual. Set the primary DNS to the address below; leave secondary DNS empty; turn off IPv6; save and reconnect. The connection test should now pass.",
                "Switch：互联网设置 → 当前设备网络 → 更改设置 → DNS 手动。主 DNS 填下面这个地址；次 DNS 留空；关闭 IPv6；保存并重新连接。此时联网测试应能通过。"
            )
        )
        val ip = Bus.ip
        val ipRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rRect(Pal.SUCCESS_BG, 14f)
            setPadding(dpI(12f), dpI(9f), dpI(8f), dpI(9f))
        }
        val ipTv = textView(
            ip ?: I18n.s("Start the service, then come back for the address", "先启动服务，再回来查看地址"),
            if (ip != null) 18f else 12f,
            if (ip != null) Pal.FOREST else Pal.INK_SOFT,
            serif = ip != null, bold = ip != null
        )
        if (ip != null) ipTv.typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
        ipRow.addView(ipTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (ip != null) {
            val cp = iconButton(R.drawable.ic_copy, Pal.FOREST, Pal.CARD, 34f, I18n.s("Copy IP", "复制 IP"))
            cp.setOnClickListener { copy(ip, I18n.s("Switch DNS address copied", "已复制 Switch DNS 地址")) }
            ipRow.addView(cp, LinearLayout.LayoutParams(dpI(34f), dpI(34f)))
        }
        val step3Row = step3.getChildAt(0) as LinearLayout
        val step3Col = step3Row.getChildAt(1) as LinearLayout
        step3Col.addView(ipRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dpI(10f) })
        content.addView(step3, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dpI(10f) })

        content.addView(stepCard(
            "4",
            I18n.s("Enter the game and confirm sync", "进游戏确认同步"),
            I18n.s(
                "In game: Options → Zelda Notes = Use → load a save. Wait about 10–20 seconds; the Home connection status changes to \"Switch connected\". Then open \"Data panel\" to see the map, atlas, Hall of Fallen Foes and Threads of Time.",
                "进入游戏 → 选项 → Zelda Notes = Use → 读档。等待约 10–20 秒，首页连接状态会变成「Switch 已连接」。然后点「数据面板」，就能查看地图、图鉴、万魔殿和时之轨迹。"
            )
        ), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dpI(18f) })

        // checklist
        content.addView(sectionTitle(I18n.s("Quick checklist", "快速检查清单")), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dpI(8f) })
        val checkCard = card(22f).apply { setPadding(dpI(15f), dpI(12f), dpI(15f), dpI(12f)) }
        val checks = listOf(
            I18n.s("Root access granted to this app", "手机已授予本应用 Root 权限") to (Bus.rootOk == true),
            I18n.s("Wi-Fi connected or phone hotspot enabled", "已连接 Wi-Fi 或开启手机热点") to (Bus.ip != null),
            I18n.s("Home shows \"Service running\"", "首页显示「服务运行中」") to (Bus.phase == Phase.RUNNING),
            I18n.s("Switch DNS is set to the address shown in the app", "Switch 的 DNS 填的是本应用显示的地址") to false,
            I18n.s("IPv6 is turned off on the Switch", "Switch 已关闭 IPv6") to false
        )
        for ((idx, pair) in checks.withIndex()) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val mark = textView(if (pair.second) "✓" else "·", 15f, if (pair.second) Pal.FOREST_MID else Pal.INK_FAINT, bold = true, gravity = Gravity.CENTER)
            row.addView(mark, LinearLayout.LayoutParams(dpI(22f), LinearLayout.LayoutParams.WRAP_CONTENT))
            row.addView(textView(pair.first, 12.5f, Pal.INK), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            checkCard.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = if (idx == 0) 0 else dpI(9f)
            })
        }
        content.addView(checkCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dpI(18f) })

        // FAQ
        content.addView(sectionTitle(I18n.s("Troubleshooting", "常见问题")), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dpI(8f) })
        val faqs = listOf(
            I18n.s("Switch connection test fails?", "Switch 连接测试失败？") to I18n.s(
                "Make sure the Switch and phone are on the same Wi-Fi and the router has not enabled AP isolation; make sure the DNS is the current address shown on Home; turn off IPv6 on the Switch; disconnect and reconnect Wi-Fi, then test again.",
                "确认 Switch 与手机在同一 Wi-Fi，且路由器没有开启 AP 隔离；确认 DNS 填的是首页显示的当前地址；关闭 Switch 的 IPv6；把 Wi-Fi 断掉重连一次再测试。"
            ),
            I18n.s("Stuck on \"Waiting for Switch…\"?", "一直显示「等待 Switch 连接…」？") to I18n.s(
                "Make sure the game is the patched 1.1.1 NUP and Zelda Notes is set to Use in game. Stay in the game for a few seconds after loading. Open \"Logs\" and look for login, map sync or DNS query entries.",
                "确认游戏是打过补丁的 1.1.1 NUP，并且游戏内 Zelda Notes 设为 Use。读档后在游戏里停留几秒。打开「日志」查看有没有 login、map sync 或 DNS 查询记录。"
            ),
            I18n.s("Stopped working after changing Wi-Fi or hotspot?", "换了 Wi-Fi 或热点后失效？") to I18n.s(
                "The app updates the DNS answer address and port forwarding automatically. If the phone IP changed, set the Switch DNS to the new address shown on Home, then reconnect.",
                "应用会自动更新 DNS 应答地址和端口转发。若手机 IP 变了，请把 Switch 的 DNS 改成首页新显示的地址，再重连网络。"
            ),
            I18n.s("Why is root required?", "为什么必须要 Root？") to I18n.s(
                "The Switch sends DNS queries to port 53 and connectivity checks to port 80. Normal Android apps cannot listen on those system ports, so the app uses su to add iptables redirect rules that match only this phone's IP and forward traffic to high app ports. The server itself is pure Kotlin and does not use Termux or chroot.",
                "Switch 会把 DNS 请求发到 53 端口、联网检测发到 80 端口。Android 普通应用不能监听这些系统端口，所以应用用 su 添加仅针对本机 IP 的 iptables 转发规则，把流量转到应用的高位端口。服务端是完全原生的 Kotlin 实现，不依赖 Termux 或 chroot。"
            ),
            I18n.s("How do I keep it reliable?", "怎样最省心、不掉线？") to I18n.s(
                "Keep the foreground notification while running; in Settings, allow ignoring battery optimization and allow notifications; keeping the phone on a charger is best. Some systems also need Auto-start and Background running enabled in battery settings.",
                "运行期间保持前台通知；在「设置」里允许忽略电池优化、允许通知；最好插着充电器。部分系统还需要在电池设置中允许「自启动」和「后台运行」。"
            ),
            I18n.s("Where is my data? How do I back it up?", "数据存在哪里？怎么备份？") to I18n.s(
                "Data lives in app-private storage (SQLite database, photos, uploads, reports). Settings → Export data backup packs it into Downloads / ZeldaNotesOffline on the phone. Export before uninstalling.",
                "数据保存在应用私有目录（SQLite 数据库、照片、上传、报告）。「设置 → 导出数据备份」会打包到手机「下载 / ZeldaNotesOffline」，卸载应用前请先导出。"
            )
        )
        for (qa in faqs) {
            val c = card(20f).apply { setPadding(dpI(14f), dpI(12f), dpI(14f), dpI(12f)) }
            c.addView(textView(qa.first, 13f, Pal.INK, medium = true))
            val a = textView(qa.second, 12f, Pal.INK_SOFT)
            a.setLineSpacing(dp(2f), 1f)
            c.addView(a, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dpI(5f) })
            content.addView(c, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dpI(9f) })
        }

        // architecture
        val arch = card(22f, Pal.PARCHMENT).apply { setPadding(dpI(15f), dpI(13f), dpI(15f), dpI(13f)) }
        arch.addView(textView(I18n.s("Architecture", "技术架构"), 13f, Pal.INK, bold = true))
        val at = textView(
            I18n.s(
                "Native Kotlin foreground service · gRPC(h2c) / OkHttp transport · SQLite persistence · strict 90DNS · iptables port forwarding\nPorts: gRPC 6677, panel 6678; DNS 53 → 15553, connectivity test 80 → 15580.",
                "原生 Kotlin 前台服务 · gRPC(h2c) / OkHttp 传输 · SQLite 持久化 · 严格 90DNS · iptables 端口转发\n端口：gRPC 6677、面板 6678；DNS 53 → 15553、联网检测 80 → 15580。"
            ),
            11.5f, Pal.INK_SOFT
        )
        at.setLineSpacing(dp(2f), 1f)
        arch.addView(at, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dpI(5f) })
        content.addView(arch, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dpI(6f) })

        val foot = textView(I18n.s("Unofficial personal project · Not affiliated with Nintendo", "非官方个人项目 · 与任天堂无关"), 11f, Pal.INK_FAINT, gravity = Gravity.CENTER)
        content.addView(foot, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dpI(20f) })
    }

    private fun stepCard(num: String, title: String, body: String): LinearLayout {
        val c = card(22f).apply { setPadding(dpI(14f), dpI(14f), dpI(14f), dpI(14f)) }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP }
        val n = textView(num, 13f, Pal.CREAM_TEXT, serif = true, bold = true, gravity = Gravity.CENTER)
        n.background = rGradient(intArrayOf(Pal.FOREST_MID, Pal.FOREST), 22f)
        row.addView(n, LinearLayout.LayoutParams(dpI(28f), dpI(28f)))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(textView(title, 15f, Pal.INK, serif = true, bold = true))
        val b = textView(body, 12.5f, Pal.INK_SOFT)
        b.setLineSpacing(dp(2.5f), 1f)
        col.addView(b, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dpI(5f) })
        row.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dpI(10f) })
        c.addView(row)
        return c
    }

    private fun copy(text: String, label: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("ZeldaNotes", text))
        Toast.makeText(this, label, Toast.LENGTH_SHORT).show()
    }
}
