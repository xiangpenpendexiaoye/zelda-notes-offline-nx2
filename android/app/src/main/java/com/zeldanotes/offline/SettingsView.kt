package com.zeldanotes.offline

import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import java.util.Locale

class SettingsView(private val activity: MainActivity) : ScrollView(activity) {
    private val root = LinearLayout(activity)
    private lateinit var swBoot: Switch
    private lateinit var swAwake: Switch
    private lateinit var tvBattery: TextView
    private lateinit var tvNotif: TextView
    private lateinit var tvNetwork: TextView
    private lateinit var tvData: TextView
    private var updatingSwitches = false

    init {
        isFillViewport = true
        overScrollMode = View.OVER_SCROLL_NEVER
        setBackgroundColor(Pal.CREAM_BG)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(activity.dpI(16f), activity.dpI(16f), activity.dpI(16f), activity.dpI(30f))
        addView(root, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        build()
        refreshStats()
        refreshSystemStatus()
    }

    private fun build() {
        root.addView(activity.textView(I18n.s("Settings", "设置"), 21f, Pal.INK, serif = true, bold = true))
        root.addView(activity.textView(I18n.s("Runtime, network and local data", "运行方式、网络与本地数据"), 12f, Pal.INK_SOFT),
            LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(4f); bottomMargin = activity.dpI(14f) })

        // ---------------- language
        root.addV(activity.sectionTitle(I18n.s("Language", "语言")), mb = activity.dpI(8f))
        val langCard = sectionCard()
        addRow(
            langCard, R.drawable.ic_language,
            I18n.s("App language", "应用语言"),
            I18n.s("English (default) or Simplified Chinese. The built-in data panel follows too.", "English（默认）或简体中文；内置数据面板同步切换。"),
            button(I18n.s("Change", "更改")) { showLanguagePicker() }, true, stack = true
        )
        root.addV(langCard, mb = activity.dpI(16f))

        // ---------------- runtime
        root.addV(activity.sectionTitle(I18n.s("Runtime", "运行")), mb = activity.dpI(8f))
        val runCard = sectionCard()
        swBoot = makeSwitch {
            prefs().startOnBoot = it
            toast(if (it) I18n.s("Boot auto-start enabled", "已开启开机自启") else I18n.s("Boot auto-start disabled", "已关闭开机自启"))
        }
        addRow(runCard, R.drawable.ic_bell, I18n.s("Start on boot", "开机自动启动"),
            I18n.s("Restore the service automatically after a reboot (system auto-start permission required)", "重启手机后自动恢复服务（需要系统允许自启动）"), swBoot, false)
        addDivider(runCard)
        swAwake = makeSwitch {
            prefs().keepAwake = it
            toast(I18n.s("Saved. Takes effect the next time the service starts.", "已保存，下次启动服务时生效"))
        }
        addRow(runCard, R.drawable.ic_battery, I18n.s("Prevent sleep", "防止休眠"),
            I18n.s("Keeps CPU and Wi-Fi awake so the service survives screen-off", "保持 CPU 与 Wi-Fi 唤醒，锁屏后也能持续服务"), swAwake, false)
        addDivider(runCard)
        val batteryTrailing = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        tvBattery = statusTrailing()
        batteryTrailing.addView(tvBattery)
        batteryTrailing.addView(button(I18n.s("Open settings", "去设置")) { openBatterySettings() },
            LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = activity.dpI(8f) })
        addRow(runCard, R.drawable.ic_battery, I18n.s("Ignore battery optimization", "忽略电池优化"),
            I18n.s("Stops the system from cleaning up the service in the background", "避免系统在后台清理服务"), batteryTrailing, true, stack = true)
        addDivider(runCard)
        val notifTrailing = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        tvNotif = activity.textView("", 11.5f, Pal.INK_SOFT)
        notifTrailing.addView(tvNotif)
        if (Build.VERSION.SDK_INT >= 33) {
            notifTrailing.addView(button(I18n.s("Grant", "授权")) { activity.requestNotificationPermission() },
                LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = activity.dpI(8f) })
        }
        addRow(runCard, R.drawable.ic_bell, I18n.s("Notification permission", "通知权限"),
            I18n.s("Shows service status and startup progress in the notification shade", "在通知栏显示服务状态与启动进度"), notifTrailing, true, stack = true)
        addDivider(runCard)
        tvNetwork = statusTrailing()
        val netTrailing = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        netTrailing.addView(tvNetwork)
        netTrailing.addView(button(I18n.s("Change", "切换")) { activity.showNetworkPicker() },
            LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = activity.dpI(8f) })
        addRow(runCard, R.drawable.ic_wifi, I18n.s("Preferred network interface", "首选网络接口"),
            I18n.s("When several LAN addresses exist, choose the one the Switch can reach", "有多个局域网地址时，选择 Switch 能访问到的那个"), netTrailing, true, stack = true)
        root.addV(runCard, mb = activity.dpI(16f))

        // ---------------- data
        root.addV(activity.sectionTitle(I18n.s("Data", "数据")), mb = activity.dpI(8f))
        val dataCard = sectionCard()
        tvData = statusTrailing()
        addRow(dataCard, R.drawable.ic_info, I18n.s("Local data", "本地数据"),
            I18n.s("Database, photos, uploads and reports are stored in app-private storage", "数据库、照片、上传与报告都保存在应用私有目录"), tvData, true, stack = true)
        addDivider(dataCard)
        addRow(dataCard, R.drawable.ic_cloud_upload, I18n.s("Export data backup", "导出数据备份"),
            I18n.s("Pack the database and files into Downloads / ZeldaNotesOffline", "打包数据库与文件到「下载 / ZeldaNotesOffline」"),
            button(I18n.s("Export", "导出")) { exportData() }, true, stack = true)
        addDivider(dataCard)
        val resetBtn = activity.textView(I18n.s("Reset", "重置"), 12f, Pal.DANGER, medium = true, gravity = Gravity.CENTER).apply {
            background = activity.ripple(activity.rRect(Pal.DANGER_BG, 18f))
            setPadding(activity.dpI(14f), activity.dpI(7f), activity.dpI(14f), activity.dpI(7f))
            setOnClickListener { confirmReset() }
        }
        addRow(dataCard, R.drawable.ic_trash, I18n.s("Reset all data", "重置全部数据"),
            I18n.s("Erase the database, photos, uploads and reports; cannot be undone", "清空数据库、照片、上传与报告；不可恢复"), resetBtn, true, stack = true)
        root.addV(dataCard, mb = activity.dpI(16f))

        // ---------------- about
        root.addV(activity.sectionTitle(I18n.s("About & help", "关于与帮助")), mb = activity.dpI(8f))
        val aboutCard = sectionCard()
        addRow(aboutCard, R.drawable.ic_book, I18n.s("Setup guide", "使用教程"),
            I18n.s("4-step Switch setup and troubleshooting", "4 步完成 Switch 连接与常见问题排查"), chevron { activity.openGuide() }, true, click = { activity.openGuide() })
        addDivider(aboutCard)
        addRow(aboutCard, R.drawable.ic_info, I18n.s("Version", "版本"),
            I18n.s("v2.1.0 (210) · Native Kotlin server · No Termux / chroot", "v2.1.0 (210) · 原生 Kotlin 服务端 · 无 Termux / chroot"), null, true)
        addDivider(aboutCard)
        addRow(aboutCard, R.drawable.ic_shield, I18n.s("Open-source licenses", "开源许可"),
            "Ocarina Atlas · Clawshot · Rekarina · 90DNS · gRPC · Kotlin", chevron { showLicenses() }, true, click = { showLicenses() })
        root.addV(aboutCard, mb = activity.dpI(16f))

        val note = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = activity.rRect(Pal.PARCHMENT, 18f)
            setPadding(activity.dpI(14f), activity.dpI(12f), activity.dpI(14f), activity.dpI(12f))
        }
        note.addView(activity.textView(I18n.s("Note", "说明"), 12f, Pal.INK, bold = true))
        val noteBody = activity.textView(
            I18n.s(
                "This is an unofficial personal project, not affiliated with Nintendo. Use it only with a game you legally own, for local personal use. Licenses for page assets, map data and open-source components are under Open-source licenses.",
                "本应用是非官方个人项目，与任天堂无关。请仅用于你合法持有的游戏与本地个人使用。页面素材、地图数据与开源组件的许可见「开源许可」。"
            ),
            11.5f, Pal.INK_SOFT
        )
        noteBody.setLineSpacing(activity.dp(2f), 1f)
        note.addView(noteBody, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(5f) })
        root.addV(note)
    }

    private fun prefs() = activity.prefs
    private fun toast(s: String) = activity.toast(s)

    private fun showLanguagePicker() {
        val codes = arrayOf(I18n.EN, I18n.ZH)
        val labels = arrayOf("English", "简体中文")
        val checked = if (I18n.isZh) 1 else 0
        AlertDialog.Builder(activity, R.style.Theme_ZeldaNotes_Dialog)
            .setTitle(I18n.s("App language", "应用语言"))
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                dialog.dismiss()
                activity.applyLanguage(codes[which])
            }
            .setNegativeButton(I18n.s("Cancel", "取消"), null)
            .show()
    }

    private fun sectionCard(): LinearLayout = activity.card(22f).apply {
        setPadding(activity.dpI(14f), activity.dpI(4f), activity.dpI(14f), activity.dpI(4f))
    }

    private fun makeSwitch(onChange: (Boolean) -> Unit): Switch {
        return Switch(activity).apply {
            thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(Pal.GOLD_LIGHT, Pal.INK_FAINT))
            trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(Pal.FOREST, Pal.LINE))
            setOnCheckedChangeListener { _: CompoundButton, checked: Boolean -> if (!updatingSwitches) onChange(checked) }
        }
    }

    private fun statusTrailing(): TextView = activity.textView("", 11.5f, Pal.INK_SOFT, gravity = Gravity.END)

    private fun button(text: String, onClick: () -> Unit): TextView {
        return activity.textView(text, 12f, Pal.FOREST, medium = true, gravity = Gravity.CENTER).apply {
            background = activity.ripple(activity.rRect(Pal.CARD, 18f, Pal.LINE, 1f))
            setPadding(activity.dpI(14f), activity.dpI(7f), activity.dpI(14f), activity.dpI(7f))
            setOnClickListener { onClick() }
        }
    }

    private fun chevron(onClick: () -> Unit): View = activity.icon(R.drawable.ic_chevron_right, 20f, Pal.INK_FAINT).apply {
        setOnClickListener { onClick() }
    }

    private fun addDivider(card: LinearLayout) {
        val v = View(activity).apply { setBackgroundColor(Pal.LINE) }
        card.addView(v, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, activity.dpI(1f)).apply {
            marginStart = activity.dpI(46f); marginEnd = activity.dpI(2f)
        })
    }

    private fun addRow(card: LinearLayout, iconRes: Int, title: String, subtitle: String, trailing: View?, center: Boolean,
                       click: (() -> Unit)? = null, stack: Boolean = false) {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (center) Gravity.CENTER_VERTICAL else Gravity.CENTER_VERTICAL
            setPadding(activity.dpI(2f), activity.dpI(12f), activity.dpI(2f), if (stack) activity.dpI(3f) else activity.dpI(12f))
            if (click != null) {
                setOnClickListener { click() }
                isClickable = true
            }
        }
        val iconBg = LinearLayout(activity).apply {
            gravity = Gravity.CENTER
            background = activity.rRect(Pal.PARCHMENT, 12f)
        }
        val ic = activity.icon(iconRes, 19f, Pal.FOREST_MID)
        iconBg.addView(ic, LinearLayout.LayoutParams(activity.dpI(19f), activity.dpI(19f)))
        row.addView(iconBg, LinearLayout.LayoutParams(activity.dpI(36f), activity.dpI(36f)))
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        col.addView(activity.textView(title, 14f, Pal.INK, medium = true))
        val sub = activity.textView(subtitle, 11.5f, Pal.INK_SOFT)
        col.addView(sub, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(3f) })
        row.addView(col, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = activity.dpI(11f); marginEnd = activity.dpI(6f) })
        if (trailing != null && !stack) {
            row.addView(trailing, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        }
        card.addView(row, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        if (trailing != null && stack) {
            val wrap = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                setPadding(activity.dpI(49f), 0, activity.dpI(4f), activity.dpI(11f))
            }
            wrap.addView(trailing, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
            card.addView(wrap, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
    }

    private fun refreshSystemStatus() {
        if (!::tvBattery.isInitialized) return
        val pm = activity.getSystemService(PowerManager::class.java)
        val ignored = try { pm?.isIgnoringBatteryOptimizations(activity.packageName) == true } catch (_: Exception) { false }
        tvBattery.text = if (ignored) I18n.s("Ignored", "已忽略") else I18n.s("Not set", "未设置")
        tvBattery.setTextColor(if (ignored) Pal.SUCCESS_INK else Pal.INK_SOFT)
        if (Build.VERSION.SDK_INT >= 33) {
            val granted = activity.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
            tvNotif.text = if (granted) I18n.s("Granted", "已授权") else I18n.s("Not granted", "未授权")
            tvNotif.setTextColor(if (granted) Pal.SUCCESS_INK else Pal.DANGER)
        } else {
            tvNotif.text = I18n.s("Granted", "已授权")
            tvNotif.setTextColor(Pal.SUCCESS_INK)
        }
        updatingSwitches = true
        swBoot.isChecked = prefs().startOnBoot
        swAwake.isChecked = prefs().keepAwake
        updatingSwitches = false
        refreshNetworkText()
        refreshStats()
    }

    private fun refreshNetworkText() {
        if (!::tvNetwork.isInitialized) return
        val c = NetInfo.choose(activity, prefs())
        tvNetwork.text = if (c != null) "${c.label} · ${c.ip}" else I18n.s("Not connected", "未连接")
        tvNetwork.setTextColor(if (c != null) Pal.SUCCESS_INK else Pal.DANGER)
    }

    fun refreshStats() {
        if (!::tvData.isInitialized) return
        val size = BackupUtil.dataSize(activity)
        val s = Bus.stats
        val events = (s?.get("events") as? Number)?.toLong()
        val docs = (s?.get("docs") as? Number)?.toLong()
        tvData.text = if (s == null || events == null) {
            I18n.s("${BackupUtil.formatBytes(size)} · No session data yet", "${BackupUtil.formatBytes(size)} · 暂无会话数据")
        } else {
            I18n.s("${BackupUtil.formatBytes(size)} · $events events · ${docs ?: 0} docs", "${BackupUtil.formatBytes(size)} · 事件 $events · 文档 ${docs ?: 0}")
        }
    }

    fun onBusEvent() {
        refreshNetworkText()
        refreshStats()
    }

    private fun openBatterySettings() {
        try {
            val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${activity.packageName}"))
            activity.startActivity(i)
        } catch (_: Exception) {
            try {
                activity.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Exception) {
                toast(I18n.s("Could not open battery optimization settings. Allow background running manually in system settings.", "无法打开电池优化设置，请手动在系统设置中允许后台运行"))
            }
        }
    }

    private fun exportData() {
        if (Bus.phase == Phase.RUNNING) {
            AlertDialog.Builder(activity, R.style.Theme_ZeldaNotes_Dialog)
                .setTitle(I18n.s("Service is running", "服务正在运行"))
                .setMessage(I18n.s(
                    "Exporting while the service is running may not be a fully consistent database snapshot. Stopping the service first is recommended. Continue anyway?",
                    "运行中导出的数据库可能不是完全一致的快照。建议先停止服务再导出。仍要继续吗？"
                ))
                .setNegativeButton(I18n.s("Not now", "先不导出"), null)
                .setPositiveButton(I18n.s("Export anyway", "继续导出")) { _, _ -> doExport() }
                .show()
            return
        }
        doExport()
    }

    private fun doExport() {
        toast(I18n.s("Exporting data backup…", "正在导出数据备份…"))
        Thread {
            val msg = BackupUtil.export(activity)
            activity.runOnUiThread { toast(msg) }
        }.start()
    }

    private fun confirmReset() {
        if (Bus.phase != Phase.STOPPED) {
            AlertDialog.Builder(activity, R.style.Theme_ZeldaNotes_Dialog)
                .setTitle(I18n.s("Service is running", "服务正在运行"))
                .setMessage(I18n.s("Stop the service on the Home tab first, then reset all data.", "请先到首页停止服务，再重置全部数据。"))
                .setPositiveButton(I18n.s("OK", "知道了"), null)
                .show()
            return
        }
        AlertDialog.Builder(activity, R.style.Theme_ZeldaNotes_Dialog)
            .setTitle(I18n.s("Reset all data?", "重置全部数据？"))
            .setMessage(I18n.s(
                "All Zelda Notes data saved on this phone (database, photos, uploads and reports) will be deleted. This cannot be undone.\n\nExporting a backup first is recommended.",
                "将删除本机保存的所有 Zelda Notes 数据（数据库、照片、上传与报告），此操作不可恢复。\n\n建议先导出备份。"
            ))
            .setNegativeButton(I18n.s("Cancel", "取消"), null)
            .setPositiveButton(I18n.s("Reset", "重置")) { _, _ ->
                if (BackupUtil.reset(activity)) {
                    Bus.setStats(null)
                    toast(I18n.s("All local data was reset", "已重置全部本地数据"))
                    refreshStats()
                } else {
                    toast(I18n.s("Reset failed. Please try again.", "重置失败，请重试"))
                }
            }
            .show()
    }

    private fun showLicenses() {
        val en = """
            ZeldaNotesOffline v2.1.0
            Native Kotlin local server · Contains no game ROM or NUP files.

            Third-party data and open-source components:
            • Ocarina Atlas — AGPL-3.0 (maps, atlas data and zh-CN translations)
            • Clawshot — MIT (Gold Skulltula census data)
            • Rekarina — GPL-3.0 (save-format reference)
            • 90DNS — GPL-2.0 (strict DNS rules)
            • gRPC-Java / OkHttp / Okio — Apache-2.0
            • Kotlin / kotlinx standard library — Apache-2.0
            • MessagePack for Java — Apache-2.0
            • App icon and in-app logo come from logo.jpeg provided by the project owner

            Full license texts are bundled in the app's assets:
            · atlas/LICENSE-Ocarina-Atlas.txt
            · atlas/LICENSE-Clawshot-MIT.txt
            · dns/LICENSE-90dns-GPL-2.0.txt

            This app is an unofficial personal project and is not affiliated with Nintendo. All trademarks belong to their respective owners.
        """.trimIndent()
        val zh = """
            ZeldaNotesOffline v2.1.0
            原生 Kotlin 本地服务端 · 不包含任何游戏 ROM 或 NUP 文件。

            第三方数据与开源组件：
            • Ocarina Atlas — AGPL-3.0（地图、图鉴数据与 zh-CN 翻译）
            • Clawshot — MIT（金蜘蛛普查数据）
            • Rekarina — GPL-3.0（存档格式参考）
            • 90DNS — GPL-2.0（严格 DNS 规则）
            • gRPC-Java / OkHttp / Okio — Apache-2.0
            • Kotlin / kotlinx 标准库 — Apache-2.0
            • MessagePack for Java — Apache-2.0
            • 应用图标与界面 Logo 来自项目提供者提供的 logo.jpeg

            完整许可文本位于应用内置资源：
            · atlas/LICENSE-Ocarina-Atlas.txt
            · atlas/LICENSE-Clawshot-MIT.txt
            · dns/LICENSE-90dns-GPL-2.0.txt

            本应用是非官方个人项目，与任天堂无关。所有商标归其各自所有者。
        """.trimIndent()
        AlertDialog.Builder(activity, R.style.Theme_ZeldaNotes_Dialog)
            .setTitle(I18n.s("Open-source licenses & notes", "开源许可与说明"))
            .setMessage(I18n.s(en, zh))
            .setPositiveButton(I18n.s("Close", "关闭"), null)
            .show()
    }
}
