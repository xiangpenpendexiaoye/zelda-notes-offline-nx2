package com.zeldanotes.offline

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale
import kotlin.math.roundToInt

class HomeView(private val activity: MainActivity) : ScrollView(activity) {
    private val root = LinearLayout(activity)

    private lateinit var tvState: TextView
    private lateinit var tvStateSub: TextView
    private lateinit var powerBtn: ImageView
    private lateinit var tvRootChip: TextView
    private lateinit var tvNetChip: TextView
    private lateinit var progressBox: LinearLayout
    private lateinit var tvStage: TextView
    private lateinit var tvPercent: TextView
    private lateinit var bar: ProgressBarView
    private lateinit var tvStageDetail: TextView
    private lateinit var stepsBox: LinearLayout
    private lateinit var successStrip: LinearLayout
    private lateinit var errorBox: LinearLayout
    private lateinit var tvError: TextView
    private lateinit var btnRetry: TextView
    private lateinit var prereqCard: LinearLayout
    private lateinit var tvPreRoot: TextView
    private lateinit var tvPreNet: TextView
    private lateinit var connectCard: LinearLayout
    private lateinit var tvUrl: TextView
    private lateinit var tvDns: TextView
    private lateinit var tvConnStatus: TextView
    private lateinit var connDot: View
    private lateinit var statsCard: LinearLayout
    private val statValues = ArrayList<TextView>()
    private lateinit var recentBox: LinearLayout
    private var lastSteps: List<StepState>? = null

    init {
        isFillViewport = true
        overScrollMode = View.OVER_SCROLL_NEVER
        setBackgroundColor(Pal.CREAM_BG)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(activity.dpI(16f), activity.dpI(14f), activity.dpI(16f), activity.dpI(30f))
        addView(root, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        build()
        render()
    }

    private fun build() {
        buildStatusCard()
        buildPrereqCard()
        buildConnectCard()
        buildStatsCard()
        buildQuickActions()
        buildRecentLogs()
        val footer = activity.textView(
            I18n.s("Unofficial personal project · Not affiliated with Nintendo\nFor local offline use only", "非官方个人项目 · 与任天堂无关\n仅用于本地离线使用"),
            11f, Pal.INK_FAINT, gravity = Gravity.CENTER
        )
        footer.setLineSpacing(activity.dp(3f), 1f)
        root.addV(footer, mt = activity.dpI(22f), mb = activity.dpI(4f))
    }

    private fun buildStatusCard() {
        val card = activity.card(28f).apply {
            setPadding(activity.dpI(18f), activity.dpI(18f), activity.dpI(18f), activity.dpI(18f))
        }
        root.addV(card, mb = activity.dpI(12f))

        val top = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val texts = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        tvState = activity.textView(I18n.s("Service not started", "服务未启动"), 23f, Pal.INK, serif = true, bold = true)
        tvStateSub = activity.textView(I18n.s("Tap the button to turn your phone into an offline server", "点一下按钮，让手机当离线服务器"), 12.5f, Pal.INK_SOFT)
        texts.addView(tvState)
        texts.addView(tvStateSub, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(5f) })
        top.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        powerBtn = ImageView(activity).apply {
            setImageResource(R.drawable.ic_power)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(activity.dpI(18f), activity.dpI(18f), activity.dpI(18f), activity.dpI(18f))
            contentDescription = I18n.s("Start or stop service", "启动或停止服务")
            setOnClickListener {
                when (Bus.phase) {
                    Phase.RUNNING -> activity.confirmStop()
                    Phase.STARTING -> activity.toast(I18n.s("The service is starting. Please wait…", "服务正在启动，请稍候…"))
                    else -> activity.startServerWithPermissionCheck()
                }
            }
        }
        top.addView(powerBtn, LinearLayout.LayoutParams(activity.dpI(64f), activity.dpI(64f)).apply { marginStart = activity.dpI(10f) })
        card.addView(top)

        val chips = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        tvRootChip = makeChip()
        tvNetChip = makeChip()
        tvRootChip.setOnClickListener { activity.toast(I18n.s("Root access is verified with su when you start the service", "启动时会通过 su 校验 Root 权限")) }
        tvNetChip.setOnClickListener { activity.showNetworkPicker() }
        chips.addView(tvRootChip)
        chips.addView(tvNetChip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = activity.dpI(8f) })
        card.addView(chips, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(13f) })

        progressBox = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val prow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        tvStage = activity.textView("", 13f, Pal.FOREST, bold = true)
        tvPercent = activity.textView("0%", 15f, Pal.FOREST, serif = true, bold = true, gravity = Gravity.END)
        prow.addView(tvStage, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        prow.addView(tvPercent)
        progressBox.addView(prow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(18f) })
        bar = ProgressBarView(activity).apply {
            onValue = { v -> tvPercent.text = "${v.roundToInt()}%" }
        }
        progressBox.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dpI(18f)).apply { topMargin = activity.dpI(6f) })
        tvStageDetail = activity.textView("", 12f, Pal.INK_SOFT)
        progressBox.addView(tvStageDetail, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(5f) })

        stepsBox = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        progressBox.addView(stepsBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(8f) })

        successStrip = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = activity.rRect(Pal.SUCCESS_BG, 14f)
            setPadding(activity.dpI(12f), activity.dpI(9f), activity.dpI(12f), activity.dpI(9f))
            visibility = View.GONE
        }
        val okIcon = activity.icon(R.drawable.ic_check_circle, 18f, Pal.SUCCESS_INK)
        successStrip.addView(okIcon, LinearLayout.LayoutParams(activity.dpI(18f), activity.dpI(18f)))
        val okText = activity.textView(I18n.s("Startup complete. The Switch can connect now.", "启动完成，Switch 可以连接了"), 12.5f, Pal.SUCCESS_INK, medium = true)
        successStrip.addView(okText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = activity.dpI(8f) })
        progressBox.addView(successStrip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(12f) })

        errorBox = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = activity.rRect(Pal.DANGER_BG, 16f)
            setPadding(activity.dpI(13f), activity.dpI(12f), activity.dpI(13f), activity.dpI(12f))
            visibility = View.GONE
        }
        val erow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP }
        erow.addView(activity.icon(R.drawable.ic_error, 18f, Pal.DANGER), LinearLayout.LayoutParams(activity.dpI(18f), activity.dpI(18f)).apply { topMargin = activity.dpI(1f) })
        tvError = activity.textView("", 12.5f, Pal.DANGER)
        erow.addView(tvError, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = activity.dpI(8f) })
        errorBox.addView(erow)
        btnRetry = activity.textView(I18n.s("Try again", "重新尝试"), 12.5f, Pal.CREAM_TEXT, medium = true, gravity = Gravity.CENTER).apply {
            background = activity.ripple(activity.rRect(Pal.DANGER, 20f))
            setPadding(activity.dpI(16f), activity.dpI(7f), activity.dpI(16f), activity.dpI(7f))
            setOnClickListener { activity.startServerWithPermissionCheck() }
        }
        errorBox.addView(btnRetry, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = activity.dpI(10f); gravity = Gravity.END
        })
        progressBox.addView(errorBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(12f) })
        card.addView(progressBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun makeChip(): TextView {
        val tv = activity.textView("", 11.5f, Pal.INK_SOFT, medium = true, gravity = Gravity.CENTER)
        tv.setPadding(activity.dpI(10f), activity.dpI(5f), activity.dpI(10f), activity.dpI(5f))
        return tv
    }

    private fun applyChip(tv: TextView, text: String, fg: Int, bg: Int) {
        tv.text = text
        tv.setTextColor(fg)
        tv.background = activity.rRect(bg, 20f)
        tv.setPadding(activity.dpI(10f), activity.dpI(5f), activity.dpI(10f), activity.dpI(5f))
    }

    private fun buildPrereqCard() {
        prereqCard = activity.card(22f).apply {
            setPadding(activity.dpI(16f), activity.dpI(15f), activity.dpI(16f), activity.dpI(15f))
        }
        root.addV(prereqCard, mb = activity.dpI(12f))
        val title = activity.textView(I18n.s("Before you start", "启动前检查"), 15f, Pal.INK, serif = true, bold = true)
        prereqCard.addView(title)
        prereqCard.addView(activity.textView(
            I18n.s("The service requires root access to redirect the Switch's ports 53 / 80 into this app.", "服务必须使用 Root 权限，用来把 Switch 的 53 / 80 端口转入应用。"),
            12f, Pal.INK_SOFT
        ),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(4f) })
        tvPreRoot = addPrereqRow(prereqCard, R.drawable.ic_shield, I18n.s("Root access", "Root 权限"), I18n.s("Checked on start", "点击启动时校验"))
        tvPreNet = addPrereqRow(prereqCard, R.drawable.ic_wifi, I18n.s("LAN connection", "局域网连接"), I18n.s("Checking…", "正在检测…"))
        val hint = activity.textView(I18n.s("Tip: if Magisk asks for superuser access on start, choose Allow.", "提示：启动时如果 Magisk 弹出授权提示，请选择「允许」。"), 11.5f, Pal.INK_FAINT)
        prereqCard.addView(hint, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(10f) })
    }

    private fun addPrereqRow(parent: LinearLayout, iconRes: Int, title: String, value: String): TextView {
        val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val ic = activity.icon(iconRes, 18f, Pal.FOREST_MID)
        row.addView(ic, LinearLayout.LayoutParams(activity.dpI(18f), activity.dpI(18f)))
        val t = activity.textView(title, 13f, Pal.INK, medium = true)
        row.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = activity.dpI(10f) })
        val v = activity.textView(value, 12f, Pal.INK_SOFT, gravity = Gravity.END)
        v.tag = value
        row.addView(v)
        parent.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(12f) })
        return v
    }

    private fun buildConnectCard() {
        connectCard = activity.card(26f).apply {
            setPadding(activity.dpI(17f), activity.dpI(17f), activity.dpI(17f), activity.dpI(17f))
            visibility = View.GONE
        }
        root.addV(connectCard, mb = activity.dpI(12f))
        val head = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val title = activity.textView(I18n.s("Switch connection setup", "Switch 连接设置"), 16f, Pal.INK, serif = true, bold = true)
        head.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(activity.pill(I18n.s("Same Wi-Fi", "同一 Wi-Fi"), Pal.FOREST, Pal.SUCCESS_BG, 11f))
        connectCard.addView(head)

        val urlLabel = activity.textView(I18n.s("Phone / tablet access · built-in data panel", "手机 / 平板访问 · 内置数据面板"), 11.5f, Pal.INK_SOFT, medium = true)
        connectCard.addView(urlLabel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(14f) })
        val urlRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = activity.rRect(Pal.SUCCESS_BG, 14f)
            setPadding(activity.dpI(12f), activity.dpI(9f), activity.dpI(8f), activity.dpI(9f))
        }
        tvUrl = activity.textView("", 12.5f, Pal.FOREST, medium = true)
        tvUrl.typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
        tvUrl.ellipsize = TextUtils.TruncateAt.MIDDLE
        tvUrl.maxLines = 1
        urlRow.addView(tvUrl, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val copyUrl = activity.iconButton(R.drawable.ic_copy, Pal.FOREST, Pal.CARD, 34f, I18n.s("Copy URL", "复制地址"))
        copyUrl.setOnClickListener { activity.copyText(tvUrl.text.toString(), I18n.s("Panel URL copied", "已复制面板地址")) }
        urlRow.addView(copyUrl, LinearLayout.LayoutParams(activity.dpI(34f), activity.dpI(34f)).apply { marginStart = activity.dpI(4f) })
        val openUrl = activity.iconButton(R.drawable.ic_open, Pal.FOREST, Pal.CARD, 34f, I18n.s("Open panel", "打开面板"))
        openUrl.setOnClickListener { activity.switchTab(1) }
        urlRow.addView(openUrl, LinearLayout.LayoutParams(activity.dpI(34f), activity.dpI(34f)).apply { marginStart = activity.dpI(6f) })
        connectCard.addView(urlRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(6f) })

        val dnsLabel = activity.textView(I18n.s("Switch primary DNS", "Switch 主 DNS"), 11.5f, Pal.INK_SOFT, medium = true)
        connectCard.addView(dnsLabel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(14f) })
        val dnsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = activity.rGradient(intArrayOf(Pal.FOREST_DEEP, Pal.FOREST), 16f)
            setPadding(activity.dpI(15f), activity.dpI(10f), activity.dpI(9f), activity.dpI(10f))
        }
        tvDns = activity.textView("", 25f, Pal.CREAM_TEXT, serif = true, bold = true)
        tvDns.typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
        dnsRow.addView(tvDns, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val copyDns = activity.iconButton(R.drawable.ic_copy, Pal.FOREST_DEEP, Pal.GOLD_PALE, 36f, I18n.s("Copy DNS", "复制 DNS"))
        copyDns.setOnClickListener { activity.copyText(Bus.ip ?: "", I18n.s("Switch DNS address copied", "已复制 Switch DNS 地址")) }
        dnsRow.addView(copyDns, LinearLayout.LayoutParams(activity.dpI(36f), activity.dpI(36f)))
        connectCard.addView(dnsRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(6f) })
        connectCard.addView(activity.textView(I18n.s("Leave secondary DNS empty and turn off IPv6 on the Switch.", "次 DNS 留空；Switch 网络设置里关闭 IPv6。"), 11.5f, Pal.INK_SOFT),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(6f) })

        addMiniStep(connectCard, "1", I18n.s("Connect the Switch 2 and this phone to the same Wi-Fi (or phone hotspot)", "让 Switch 2 与这台手机连接同一个 Wi-Fi（或手机热点）"))
        addMiniStep(connectCard, "2", I18n.s("Switch: Internet Settings → Current Network → Change Settings → DNS Manual, enter the address above", "Switch：互联网设置 → 当前网络 → 更改设置 → DNS 手动，填入上面的地址"))
        addMiniStep(connectCard, "3", I18n.s("In game: Options → Zelda Notes = Use → load a save and wait for sync", "进游戏 → 选项 → Zelda Notes = Use → 读档，等待同步"))

        val connRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = activity.rRect(Pal.PARCHMENT, 14f)
            setPadding(activity.dpI(12f), activity.dpI(9f), activity.dpI(12f), activity.dpI(9f))
        }
        connDot = View(activity).apply { background = activity.rRect(Pal.GOLD, 10f) }
        connRow.addView(connDot, LinearLayout.LayoutParams(activity.dpI(8f), activity.dpI(8f)))
        tvConnStatus = activity.textView(I18n.s("Waiting for Switch…", "等待 Switch 连接…"), 12.5f, Pal.INK_SOFT, medium = true)
        connRow.addView(tvConnStatus, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = activity.dpI(8f) })
        connectCard.addView(connRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(13f) })
    }

    private fun addMiniStep(parent: LinearLayout, num: String, text: String) {
        val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP }
        val n = activity.textView(num, 11f, Pal.CREAM_TEXT, bold = true, gravity = Gravity.CENTER)
        n.background = activity.rRect(Pal.FOREST_MID, 20f)
        row.addView(n, LinearLayout.LayoutParams(activity.dpI(20f), activity.dpI(20f)))
        val t = activity.textView(text, 12f, Pal.INK_SOFT)
        row.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = activity.dpI(9f) })
        parent.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(9f) })
    }

    private fun buildStatsCard() {
        statsCard = activity.card(22f).apply {
            setPadding(activity.dpI(10f), activity.dpI(12f), activity.dpI(10f), activity.dpI(12f))
            visibility = View.GONE
        }
        root.addV(statsCard, mb = activity.dpI(16f))
        val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        val labels = listOf(I18n.s("Logins", "登录次数"), I18n.s("Sessions", "游戏会话"), I18n.s("Play time", "游玩时长"), I18n.s("Trail points", "同步轨迹"))
        for (label in labels) {
            val tile = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
            val value = activity.textView("0", 20f, Pal.FOREST, serif = true, bold = true, gravity = Gravity.CENTER)
            val cap = activity.textView(label, 10.5f, Pal.INK_SOFT, gravity = Gravity.CENTER)
            tile.addView(value)
            tile.addView(cap, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(3f) })
            row.addView(tile, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            statValues.add(value)
        }
        statsCard.addView(row)
    }

    private fun buildQuickActions() {
        root.addV(activity.sectionTitle(I18n.s("More", "更多功能")), mt = activity.dpI(2f), mb = activity.dpI(8f))
        val actions = listOf(
            Quad(R.drawable.ic_map, I18n.s("Data panel", "数据面板"), I18n.s("Map · Atlas · Hall", "地图 · 图鉴 · 万魔殿"), Pal.SUCCESS_BG, Pal.FOREST_MID) { activity.switchTab(1) },
            Quad(R.drawable.ic_book, I18n.s("Setup guide", "使用教程"), I18n.s("Setup & fixes", "Switch 设置与排查"), Pal.AMBER_BG, Pal.GOLD) { activity.openGuide() },
            Quad(R.drawable.ic_list, I18n.s("Service log", "服务日志"), I18n.s("Live events", "实时查看连接事件"), Color.parseColor("#EEF1F4"), Color.parseColor("#4A7086")) { activity.switchTab(2) },
            Quad(R.drawable.ic_sliders, I18n.s("Data & settings", "数据与设置"), I18n.s("Backup & autostart", "备份 · 自启 · 电池"), Pal.PARCHMENT, Pal.INK_SOFT) { activity.switchTab(3) }
        )
        for (pair in actions.chunked(2)) {
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            for (q in pair) {
                val c = activity.card(20f).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.START
                    setPadding(activity.dpI(13f), activity.dpI(12f), activity.dpI(12f), activity.dpI(12f))
                    setOnClickListener { q.onClick() }
                }
                val icBox = LinearLayout(activity).apply {
                    gravity = Gravity.CENTER
                    background = activity.rRect(q.iconBg, 13f)
                }
                val ic = activity.icon(q.iconRes, 22f, q.iconTint)
                icBox.addView(ic, LinearLayout.LayoutParams(activity.dpI(22f), activity.dpI(22f)))
                c.addView(icBox, LinearLayout.LayoutParams(activity.dpI(40f), activity.dpI(40f)))
                c.addView(activity.textView(q.title, 14.5f, Pal.INK, bold = true),
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(9f) })
                c.addView(activity.textView(q.subtitle, 10.5f, Pal.INK_SOFT),
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(3f) })
                row.addView(c, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = if (pair.indexOf(q) == 0) activity.dpI(6f) else 0
                    marginStart = if (pair.indexOf(q) == 1) activity.dpI(6f) else 0
                })
            }
            root.addV(row, mt = activity.dpI(4f), mb = activity.dpI(4f))
        }
    }

    data class Quad(val iconRes: Int, val title: String, val subtitle: String, val iconBg: Int, val iconTint: Int, val onClick: () -> Unit)

    private fun buildRecentLogs() {
        val head = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(activity.sectionTitle(I18n.s("Recent activity", "最近动态")), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val all = activity.textView(I18n.s("All logs  →", "全部日志  →"), 12f, Pal.FOREST, medium = true)
        all.setPadding(activity.dpI(6f), activity.dpI(4f), activity.dpI(4f), activity.dpI(4f))
        all.setOnClickListener { activity.switchTab(2) }
        head.addView(all)
        root.addV(head, mt = activity.dpI(16f), mb = activity.dpI(8f))
        val card = activity.card(22f).apply { setPadding(activity.dpI(14f), activity.dpI(12f), activity.dpI(14f), activity.dpI(12f)) }
        root.addV(card, mb = activity.dpI(4f))
        recentBox = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        card.addView(recentBox)
    }

    fun render() {
        if (!::tvState.isInitialized) return
        val phase = Bus.phase
        when (phase) {
            Phase.STOPPED -> {
                tvState.text = I18n.s("Service not started", "服务未启动")
                tvStateSub.text = I18n.s("Tap the button to turn your phone into an offline server", "点一下按钮，让手机当离线服务器")
                setPower(active = true, running = false, busy = false)
                prereqCard.visibility = View.VISIBLE
                connectCard.visibility = View.GONE
                statsCard.visibility = View.GONE
                progressBox.visibility = View.GONE
                bar.failed = false
            }
            Phase.STARTING -> {
                tvState.text = I18n.s("Starting service", "正在启动服务")
                tvStateSub.text = I18n.s("Stay on this screen for a few seconds", "请勿退出，几秒钟就好")
                setPower(active = false, running = false, busy = true)
                prereqCard.visibility = View.GONE
                connectCard.visibility = View.GONE
                statsCard.visibility = View.GONE
                progressBox.visibility = View.VISIBLE
                stepsBox.visibility = View.VISIBLE
                successStrip.visibility = View.GONE
                errorBox.visibility = View.GONE
                bar.failed = false
                bar.setProgress(Bus.progress, true)
                tvStage.text = Bus.stepTitle.ifBlank { I18n.s("Preparing…", "准备中…") }
                tvStageDetail.text = Bus.stepDetail
            }
            Phase.RUNNING -> {
                tvState.text = I18n.s("Service running", "服务运行中")
                tvStateSub.text = I18n.s("Zelda Notes is ready · keeping it charging is recommended", "Zelda Notes 已就绪 · 建议保持充电")
                setPower(active = true, running = true, busy = false)
                prereqCard.visibility = View.GONE
                connectCard.visibility = View.VISIBLE
                statsCard.visibility = View.VISIBLE
                progressBox.visibility = View.VISIBLE
                stepsBox.visibility = View.GONE
                successStrip.visibility = View.VISIBLE
                errorBox.visibility = View.GONE
                bar.failed = false
                bar.snap(100)
                tvStage.text = I18n.s("Service ready", "服务已就绪")
                tvPercent.text = "100%"
                tvStageDetail.text = I18n.s("All 6 startup steps completed", "6 项启动步骤全部完成")
                val ip = Bus.ip ?: ""
                tvUrl.text = "http://$ip:6678"
                tvDns.text = ip
            }
            Phase.ERROR -> {
                tvState.text = I18n.s("Startup incomplete", "启动未完成")
                tvStateSub.text = I18n.s("Fix the issue below, then try again", "按下方提示处理后可以重试")
                setPower(active = true, running = false, busy = false)
                prereqCard.visibility = View.GONE
                connectCard.visibility = View.GONE
                statsCard.visibility = View.GONE
                progressBox.visibility = View.VISIBLE
                stepsBox.visibility = View.VISIBLE
                successStrip.visibility = View.GONE
                errorBox.visibility = View.VISIBLE
                bar.failed = true
                bar.snap(Bus.progress.coerceAtLeast(4))
                tvStage.text = I18n.s("Problem during startup", "启动遇到问题")
                tvStageDetail.text = Bus.stepTitle
                tvError.text = Bus.error ?: I18n.s("Unknown error", "未知错误")
            }
            Phase.STOPPING -> {
                tvState.text = I18n.s("Stopping…", "正在停止…")
                tvStateSub.text = I18n.s("Almost done", "马上就好")
                setPower(active = false, running = false, busy = true)
            }
        }
        renderChips()
        if (phase == Phase.RUNNING) renderConnStatus()
        if (stepsChanged()) rebuildSteps()
        if (phase == Phase.RUNNING) renderStats()
        renderRecentLogs()
    }

    private fun setPower(active: Boolean, running: Boolean, busy: Boolean) {
        powerBtn.isEnabled = active
        powerBtn.alpha = if (busy) 0.65f else 1f
        powerBtn.setColorFilter(Pal.CREAM_TEXT)
        val colors = when {
            busy -> intArrayOf(Pal.GOLD, Pal.GOLD_LIGHT)
            running -> intArrayOf(Pal.DANGER, Color.parseColor("#D07B61"))
            else -> intArrayOf(Pal.FOREST_MID, Pal.FOREST)
        }
        powerBtn.background = activity.rGradient(colors, 32f, GradientDrawable.Orientation.TL_BR)
        powerBtn.elevation = activity.dp(if (busy) 0f else 3f)
        powerBtn.contentDescription = if (running) I18n.s("Stop service", "停止服务") else I18n.s("Start service", "启动服务")
    }

    private fun renderChips() {
        val rootOk = Bus.rootOk
        when (rootOk) {
            true -> applyChip(tvRootChip, I18n.s("Root granted", "Root 已授权"), Pal.SUCCESS_INK, Pal.SUCCESS_BG)
            false -> applyChip(tvRootChip, I18n.s("Root denied", "Root 未授权"), Pal.DANGER, Pal.DANGER_BG)
            null -> applyChip(tvRootChip, if (Bus.phase == Phase.STARTING) I18n.s("Checking root…", "Root 校验中…") else I18n.s("Root not checked", "Root 待校验"), Pal.INK_SOFT, Pal.PARCHMENT)
        }
        val ip = Bus.ip
        val netLabel = Bus.iface?.let { NetInfo.labelFor(it) } ?: Bus.ifaceLabel ?: I18n.s("LAN", "局域网")
        if (ip != null) applyChip(tvNetChip, "$netLabel · $ip", Pal.FOREST, Pal.SUCCESS_BG)
        else applyChip(tvNetChip, I18n.s("No Wi-Fi", "未连接 Wi-Fi"), Pal.DANGER, Pal.DANGER_BG)
        if (::tvPreRoot.isInitialized) {
            tvPreRoot.text = when (rootOk) {
                true -> I18n.s("Granted", "已授权")
                false -> I18n.s("Denied", "未授权")
                null -> I18n.s("Checked on start", "启动时校验")
            }
            tvPreRoot.setTextColor(when (rootOk) { true -> Pal.SUCCESS_INK; false -> Pal.DANGER; else -> Pal.INK_SOFT })
            tvPreNet.text = if (ip != null) "$netLabel $ip" else I18n.s("Not connected", "未连接")
            tvPreNet.setTextColor(if (ip != null) Pal.SUCCESS_INK else Pal.DANGER)
        }
        if (Bus.phase == Phase.RUNNING) {
            val ip2 = Bus.ip ?: ""
            tvUrl.text = "http://$ip2:6678"
            tvDns.text = ip2
        }
    }

    private fun renderConnStatus() {
        val st = Bus.stats
        val online = st?.get("online") == true
        val age = (st?.get("map_age_s") as? Number)?.toLong()
        when {
            online -> {
                tvConnStatus.text = I18n.s("Switch connected · synced ${age ?: 0}s ago", "Switch 已连接 · 最近同步 ${age ?: 0} 秒前")
                tvConnStatus.setTextColor(Pal.SUCCESS_INK)
                connDot.background = activity.rRect(Pal.LEAF, 10f)
                connDot.startPulse(true)
            }
            else -> {
                val any = ((st?.get("last_activity") as? Number)?.toDouble() ?: 0.0) > 0.0
                tvConnStatus.text = if (any) I18n.s("Data received · waiting for the next Switch sync…", "已收到数据 · 等待 Switch 下次同步…") else I18n.s("Waiting for Switch…", "等待 Switch 连接…")
                tvConnStatus.setTextColor(Pal.INK_SOFT)
                connDot.background = activity.rRect(Pal.GOLD, 10f)
                connDot.startPulse(any.not())
            }
        }
        if (Bus.networkNotice != null) {
            tvConnStatus.text = Bus.networkNotice
            tvConnStatus.setTextColor(Pal.DANGER)
        }
    }

    private fun stepsChanged(): Boolean {
        val cur = Bus.steps
        if (lastSteps != cur) {
            lastSteps = cur
            return true
        }
        return false
    }

    private fun rebuildSteps() {
        stepsBox.removeAllViews()
        val steps = Bus.steps
        for ((idx, s) in steps.withIndex()) {
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val ic = StepIconView(activity).apply { state = s.state }
            row.addView(ic, LinearLayout.LayoutParams(activity.dpI(20f), activity.dpI(20f)))
            val tv = activity.textView(s.title, 12.5f, when (s.state) {
                2 -> Pal.INK
                1 -> Pal.FOREST
                3 -> Pal.DANGER
                else -> Pal.INK_FAINT
            }, medium = s.state == 1)
            row.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = activity.dpI(9f) })
            if (s.state == 1 && s.detail.isNotEmpty()) {
                val d = activity.textView(I18n.s("Active", "进行中"), 10.5f, Pal.GOLD, medium = true)
                row.addView(d)
            } else if (s.state == 2) {
                val d = activity.textView(I18n.s("Done", "完成"), 10.5f, Pal.FOREST_MID, medium = true)
                row.addView(d)
            } else if (s.state == 3) {
                val d = activity.textView(I18n.s("Failed", "失败"), 10.5f, Pal.DANGER, medium = true)
                row.addView(d)
            }
            stepsBox.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = if (idx == 0) activity.dpI(8f) else activity.dpI(7f)
            })
        }
    }

    private fun renderStats() {
        val s = Bus.stats ?: return
        statValues[0].text = ((s["logins"] as? Number)?.toLong() ?: 0L).toString()
        statValues[1].text = ((s["sessions"] as? Number)?.toLong() ?: 0L).toString()
        val sec = (s["play_seconds"] as? Number)?.toDouble() ?: 0.0
        statValues[2].text = if (sec >= 60) String.format(Locale.US, "%d:%02d", (sec / 60).toInt(), (sec % 60).toInt()) else "${sec.toInt()}s"
        statValues[3].text = ((s["trail"] as? Number)?.toLong() ?: 0L).toString()
    }

    private fun renderRecentLogs() {
        if (!::recentBox.isInitialized) return
        recentBox.removeAllViews()
        val logs = Bus.logs
        if (logs.isEmpty()) {
            recentBox.addView(activity.textView(
                I18n.s("No activity yet. Login, map and save-flag events will show up here after you start the service.", "暂无动态。启动服务后，这里会显示登录、定位与存档同步事件。"),
                12f, Pal.INK_FAINT
            ))
            return
        }
        val tail = logs.takeLast(4).reversed()
        for ((i, l) in tail.withIndex()) {
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val t = activity.textView(String.format(Locale.US, "%tH:%tM", l.time, l.time), 10.5f, Pal.INK_FAINT)
            t.typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.NORMAL)
            row.addView(t)
            val cat = Bus.logCategory(l.kind)
            val bg = when (cat) { "error" -> Pal.DANGER_BG; "system" -> Pal.PARCHMENT; else -> Pal.SUCCESS_BG }
            val fg = when (cat) { "error" -> Pal.DANGER; "system" -> Pal.INK_SOFT; else -> Pal.FOREST }
            val badge = activity.textView(Bus.kindLabel(l.kind), 10f, fg, medium = true, gravity = Gravity.CENTER)
            badge.background = activity.rRect(bg, 8f)
            badge.setPadding(activity.dpI(6f), activity.dpI(2f), activity.dpI(6f), activity.dpI(2f))
            row.addView(badge, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = activity.dpI(6f) })
            val msg = activity.textView(l.text, 12f, Pal.INK)
            msg.maxLines = 1
            msg.ellipsize = TextUtils.TruncateAt.END
            row.addView(msg, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = activity.dpI(8f) })
            recentBox.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = if (i == 0) 0 else activity.dpI(9f)
            })
        }
    }
}
