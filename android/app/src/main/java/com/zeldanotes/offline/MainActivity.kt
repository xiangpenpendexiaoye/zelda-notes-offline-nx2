package com.zeldanotes.offline

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    val prefs: Prefs by lazy { Prefs(this) }

    private lateinit var home: HomeView
    private lateinit var panel: PanelView
    private lateinit var logs: LogsView
    private lateinit var settings: SettingsView
    private lateinit var pages: FrameLayout
    private lateinit var tvHeaderStatus: TextView
    private lateinit var headerDot: View
    private val navIcons = ArrayList<ImageView>()
    private val navIconBoxes = ArrayList<LinearLayout>()
    private val navLabels = ArrayList<TextView>()
    private var currentTab = 0
    private var pendingStart = false

    private val busListener: (String) -> Unit = { event ->
        runOnUiThread {
            when (event) {
                "state" -> {
                    updateHeader()
                    home.render()
                    panel.syncWithBus()
                    settings.onBusEvent()
                    if (currentTab == 2) logs.refresh()
                }
                "progress" -> {
                    updateHeader()
                    home.render()
                }
                "stats" -> {
                    home.render()
                    settings.onBusEvent()
                }
                "log" -> {
                    home.render()
                    if (currentTab == 2) logs.refresh()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        I18n.init(this)
        window.statusBarColor = Pal.FOREST_DEEP
        window.navigationBarColor = Pal.CARD
        if (Build.VERSION.SDK_INT >= 29) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        buildUi()
        Bus.addListener(busListener)
        refreshNetworkFromActivity()
        updateHeader()
        switchTab(savedInstanceState?.getInt(KEY_TAB, 0) ?: 0, initial = true)
        maybeCheckRoot()
        if (!prefs.welcomeSeen) showWelcome()
    }

    override fun onResume() {
        super.onResume()
        if (Bus.phase == Phase.STOPPED || Bus.phase == Phase.ERROR) refreshNetworkFromActivity()
        updateHeader()
        if (::settings.isInitialized) settings.onBusEvent()
        if (::home.isInitialized) home.render()
    }

    override fun onDestroy() {
        Bus.removeListener(busListener)
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(KEY_TAB, currentTab)
        super.onSaveInstanceState(outState)
    }

    /** Apply the in-app language immediately and rebuild this screen in place. */
    fun applyLanguage(code: String) {
        val normalized = if (code == I18n.ZH) I18n.ZH else I18n.EN
        if (normalized == I18n.lang && normalized == prefs.language) return
        I18n.set(this, normalized)
        ZeldaApp.ensureChannel(this)
        Bus.relocalize()
        ZeldaServerService.refreshNotification(this)
        recreate()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Pal.CREAM_BG)
            fitsSystemWindows = true
        }

        // ---------- header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpI(16f), dpI(13f), dpI(14f), dpI(16f))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Pal.FOREST_DEEP, Pal.FOREST, Pal.FOREST_MID)).apply {
                cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, dp(26f), dp(26f), dp(26f), dp(26f))
            }
            elevation = dp(3f)
        }
        val logo = ImageView(this).apply { setImageResource(R.drawable.logo_header); scaleType = ImageView.ScaleType.FIT_CENTER }
        header.addView(logo, LinearLayout.LayoutParams(dpI(50f), dpI(50f)))
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val title = textView("ZeldaNotesOffline", 18.5f, Pal.CREAM_TEXT, serif = true, bold = true)
        title.letterSpacing = 0.01f
        titleCol.addView(title)
        val sub = textView(I18n.s("Ocarina of Time · Offline server", "时之笛 · 本地离线服务"), 11.5f, Pal.WHITE_SOFT, medium = true)
        sub.letterSpacing = 0.04f
        titleCol.addView(sub, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dpI(4f) })
        header.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dpI(11f) })

        val statusPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rRect(0x26FFFFFF, 20f)
            setPadding(dpI(10f), dpI(6f), dpI(11f), dpI(6f))
            setOnClickListener { switchTab(0) }
        }
        headerDot = View(this).apply { background = rRect(Pal.LEAF, 10f) }
        statusPill.addView(headerDot, LinearLayout.LayoutParams(dpI(7f), dpI(7f)))
        tvHeaderStatus = textView(I18n.s("Stopped", "未启动"), 11.5f, Pal.CREAM_TEXT, medium = true)
        statusPill.addView(tvHeaderStatus, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dpI(6f) })
        header.addView(statusPill, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        // ---------- pages
        pages = FrameLayout(this)
        root.addView(pages, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        home = HomeView(this)
        panel = PanelView(this)
        logs = LogsView(this)
        settings = SettingsView(this)
        pages.addView(home, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        pages.addView(panel, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        pages.addView(logs, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        pages.addView(settings, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        // ---------- bottom nav
        val navWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rRect(Pal.CARD, 0f)
            elevation = dp(10f)
        }
        val line = View(this).apply { setBackgroundColor(Pal.LINE) }
        navWrap.addView(line, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpI(1f)))
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpI(8f), dpI(6f), dpI(8f), dpI(7f))
        }
        val items = listOf(
            Triple(R.drawable.ic_home, I18n.s("Home", "首页"), 0),
            Triple(R.drawable.ic_map, I18n.s("Panel", "面板"), 1),
            Triple(R.drawable.ic_list, I18n.s("Logs", "日志"), 2),
            Triple(R.drawable.ic_settings, I18n.s("Settings", "设置"), 3)
        )
        for ((res, label, idx) in items) {
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, dpI(3f), 0, dpI(3f))
                setOnClickListener { switchTab(idx) }
                isClickable = true
            }
            val box = LinearLayout(this).apply {
                gravity = Gravity.CENTER
                background = rRect(Color.TRANSPARENT, 15f)
            }
            val icon = ImageView(this).apply { setImageResource(res); setColorFilter(Pal.INK_FAINT); scaleType = ImageView.ScaleType.FIT_CENTER }
            box.addView(icon, LinearLayout.LayoutParams(dpI(22f), dpI(22f)))
            item.addView(box, LinearLayout.LayoutParams(dpI(48f), dpI(28f)))
            val tv = textView(label, 10.5f, Pal.INK_FAINT, medium = true, gravity = Gravity.CENTER)
            item.addView(tv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dpI(2f) })
            nav.addView(item, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            navIconBoxes.add(box); navIcons.add(icon); navLabels.add(tv)
        }
        navWrap.addView(nav, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(navWrap, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        setContentView(root)
    }

    private fun dpI(v: Number): Int = (v.toFloat() * resources.displayMetrics.density).toInt()
    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    fun switchTab(index: Int, initial: Boolean = false) {
        currentTab = index
        home.visibility = if (index == 0) View.VISIBLE else View.GONE
        panel.visibility = if (index == 1) View.VISIBLE else View.GONE
        logs.visibility = if (index == 2) View.VISIBLE else View.GONE
        settings.visibility = if (index == 3) View.VISIBLE else View.GONE
        for (i in 0..3) {
            val selected = i == index
            navIcons[i].setColorFilter(if (selected) Pal.FOREST else Pal.INK_FAINT)
            navLabels[i].setTextColor(if (selected) Pal.FOREST else Pal.INK_FAINT)
            navIconBoxes[i].background = rRect(if (selected) Pal.SUCCESS_BG else Color.TRANSPARENT, 15f)
        }
        if (index == 0) home.render()
        if (index == 1) panel.ensureLoaded()
        if (index == 2) logs.refresh()
        if (index == 3) settings.onBusEvent()
    }

    private fun updateHeader() {
        if (!::tvHeaderStatus.isInitialized) return
        val phase = Bus.phase
        val (text, color) = when (phase) {
            Phase.STOPPED -> I18n.s("Stopped", "未启动") to Color.parseColor("#9BAE9F")
            Phase.STARTING -> I18n.s("Starting ${Bus.progress}%", "启动中 ${Bus.progress}%") to Pal.GOLD_LIGHT
            Phase.RUNNING -> I18n.s("Running", "运行中") to Pal.GOLD_LIGHT
            Phase.ERROR -> I18n.s("Startup failed", "启动失败") to Color.parseColor("#FFB09C")
            Phase.STOPPING -> I18n.s("Stopping", "停止中") to Pal.GOLD_LIGHT
        }
        tvHeaderStatus.text = text
        headerDot.background = rRect(color, 10f)
        headerDot.startPulse(phase == Phase.STARTING)
    }

    private fun refreshNetworkFromActivity() {
        if (Bus.phase == Phase.RUNNING || Bus.phase == Phase.STARTING) return
        val c = NetInfo.choose(this, prefs)
        if (c != null) Bus.setNetwork(c.ip, c.iface, c.label) else Bus.setNetwork(null, null, null)
    }

    private fun maybeCheckRoot() {
        if (Bus.phase == Phase.RUNNING || Bus.phase == Phase.STARTING) return
        if (Bus.rootOk != null) return
        if (!prefs.rootGrantedOnce) return
        Thread {
            val ok = RootShell.checkRoot()
            runOnUiThread {
                if (Bus.phase == Phase.STOPPED || Bus.phase == Phase.ERROR) Bus.setRoot(ok)
            }
        }.start()
    }

    fun startServerWithPermissionCheck() {
        if (Bus.phase == Phase.STARTING || Bus.phase == Phase.STOPPING) return
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            pendingStart = true
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
            return
        }
        beginStart()
    }

    private fun beginStart() {
        val cand = NetInfo.choose(this, prefs)
        if (cand == null) {
            AlertDialog.Builder(this, R.style.Theme_ZeldaNotes_Dialog)
                .setTitle(I18n.s("No LAN connection yet", "还没有可用的局域网"))
                .setMessage(I18n.s(
                    "Connect to Wi-Fi first, or turn on the phone hotspot and let the Switch join it, then come back and start the service.\n\nIf Wi-Fi is already connected, check whether the system blocked this app's local network access.",
                    "请先连接 Wi-Fi，或开启手机热点并让 Switch 连接该热点，然后回到这里再启动服务。\n\n如果已经有 Wi-Fi，请检查系统是否禁用了本应用的本地网络权限。"
                ))
                .setPositiveButton(I18n.s("OK", "知道了"), null)
                .show()
            Bus.setNetwork(null, null, null)
            return
        }
        Bus.setNetwork(cand.ip, cand.iface, cand.label)
        try {
            ZeldaServerService.start(this)
        } catch (e: Exception) {
            toast(I18n.s("Could not start the foreground service: ${e.message ?: e.javaClass.simpleName}", "无法启动前台服务：${e.message ?: e.javaClass.simpleName}"))
        }
    }

    fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIF) {
            if (pendingStart) {
                pendingStart = false
                beginStart()
            }
            if (::settings.isInitialized) settings.onBusEvent()
        }
    }

    fun confirmStop() {
        AlertDialog.Builder(this, R.style.Theme_ZeldaNotes_Dialog)
            .setTitle(I18n.s("Stop the local service?", "停止本地服务？"))
            .setMessage(I18n.s(
                "The Switch will no longer be able to connect to Zelda Notes, and the port forwarding rules will be cleaned up.",
                "停止后 Switch 将无法连接 Zelda Notes，端口转发规则也会被清理。"
            ))
            .setNegativeButton(I18n.s("Keep running", "继续运行"), null)
            .setPositiveButton(I18n.s("Stop service", "停止服务")) { _, _ ->
                Bus.addLog("service", I18n.s("Stopping service…", "正在停止服务…"))
                ZeldaServerService.stop(this)
            }
            .show()
    }

    fun showNetworkPicker() {
        val all = NetInfo.list()
        if (all.isEmpty()) {
            toast(I18n.s("No LAN address found. Connect to Wi-Fi or turn on the hotspot first.", "未发现可用的局域网地址，请先连接 Wi-Fi 或开启热点"))
            return
        }
        val labels = all.map { "${it.label} · ${it.ip}  (${it.iface})" }.toTypedArray()
        val currentIface = prefs.selectedInterface ?: Bus.iface
        var checked = all.indexOfFirst { it.iface == currentIface }
        if (checked < 0) checked = 0
        AlertDialog.Builder(this, R.style.Theme_ZeldaNotes_Dialog)
            .setTitle(I18n.s("Choose an interface the Switch can reach", "选择 Switch 能访问到的网络接口"))
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                val c = all[which]
                prefs.selectedInterface = c.iface
                dialog.dismiss()
                if (Bus.phase == Phase.RUNNING) {
                    toast(I18n.s("Switched to ${c.label} ${c.ip}; restarting the service…", "已切换到 ${c.label} ${c.ip}，正在重启服务…"))
                    ZeldaServerService.restart(this)
                } else {
                    Bus.setNetwork(c.ip, c.iface, c.label)
                    home.render()
                    settings.onBusEvent()
                    toast(I18n.s("Selected ${c.label} · ${c.ip}", "已选择 ${c.label} · ${c.ip}"))
                }
            }
            .setNegativeButton(I18n.s("Cancel", "取消"), null)
            .show()
    }

    fun openGuide() {
        startActivity(Intent(this, GuideActivity::class.java))
    }

    fun copyText(text: String, label: String) {
        if (text.isEmpty()) {
            toast(I18n.s("Nothing to copy", "没有可复制的内容"))
            return
        }
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("ZeldaNotes", text))
        toast(label)
    }

    fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun showWelcome() {
        AlertDialog.Builder(this, R.style.Theme_ZeldaNotes_Dialog)
            .setTitle(I18n.s("Welcome to ZeldaNotesOffline", "欢迎使用 ZeldaNotesOffline"))
            .setMessage(I18n.s(
                "This app turns your phone into the local Zelda Notes server for Ocarina of Time, so you no longer need a PC.\n\n• Root access is required (for 53 / 80 port forwarding)\n• The 4-step setup guide is recommended for first-time use\n• You can change the language in Settings",
                "这个应用会把这台手机变成《时之笛》Zelda Notes 的本地服务器，不再需要开电脑。\n\n• 需要 Root 权限（用于 53 / 80 端口转发）\n• 首次使用建议先看 4 步连接教程\n• 可在「设置」中更改语言"
            ))
            .setNegativeButton(I18n.s("Later", "稍后")) { _, _ -> }
            .setPositiveButton(I18n.s("View guide", "查看教程")) { _, _ -> openGuide() }
            .setOnDismissListener { prefs.welcomeSeen = true }
            .show()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (currentTab == 1 && panel.canGoBack()) {
            panel.goBack()
            return
        }
        if (currentTab != 0) {
            switchTab(0)
            return
        }
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    companion object {
        private const val REQ_NOTIF = 41
        private const val KEY_TAB = "current_tab"
    }
}
