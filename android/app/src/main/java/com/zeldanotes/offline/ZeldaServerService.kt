package com.zeldanotes.offline

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class ZeldaServerService : Service() {
    companion object {
        const val CHANNEL_ID = "zelda_server"
        const val NOTIF_ID = 1101
        const val ACTION_START = "com.zeldanotes.offline.action.START"
        const val ACTION_STOP = "com.zeldanotes.offline.action.STOP"
        const val ACTION_RESTART = "com.zeldanotes.offline.action.RESTART"
        const val ACTION_REFRESH = "com.zeldanotes.offline.action.REFRESH"

        fun start(ctx: Context) {
            val i = Intent(ctx, ZeldaServerService::class.java).setAction(ACTION_START)
            if (android.os.Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun stop(ctx: Context) {
            try {
                ctx.startService(Intent(ctx, ZeldaServerService::class.java).setAction(ACTION_STOP))
            } catch (_: Exception) {
            }
        }

        fun restart(ctx: Context) {
            val i = Intent(ctx, ZeldaServerService::class.java).setAction(ACTION_RESTART)
            if (android.os.Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }

        /** Ask a running/starting service to rebuild its notification in the new language. */
        fun refreshNotification(ctx: Context) {
            if (Bus.phase != Phase.RUNNING && Bus.phase != Phase.STARTING) return
            try {
                ctx.startService(Intent(ctx, ZeldaServerService::class.java).setAction(ACTION_REFRESH))
            } catch (_: Exception) {
            }
        }
    }

    private lateinit var prefs: Prefs
    private lateinit var nm: NotificationManager
    private val handler = Handler(Looper.getMainLooper())
    private var executor: ExecutorService = Executors.newSingleThreadExecutor()
    private var engine: ZeldaServerEngine? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    @Volatile private var starting = false
    @Volatile private var running = false
    private val busListener: (String) -> Unit = { event ->
        if (event == "state" || event == "progress") {
            handler.post { if (starting || running) updateNotification() }
        }
    }
    private val statsTick = object : Runnable {
        override fun run() {
            if (!running) return
            try {
                val s = engine?.uiStats()
                if (s != null && s.isNotEmpty()) Bus.setStats(s)
            } catch (_: Exception) {
            }
            handler.postDelayed(this, 2000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        nm = getSystemService(NotificationManager::class.java)
        Bus.addListener(busListener)
        registerNetworkCallback()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_REFRESH -> {
                if (running || starting) handler.post { updateNotification() } else stopSelf()
                return START_STICKY
            }
            ACTION_STOP -> {
                starting = false
                executor.execute {
                    stopInternal()
                    handler.post {
                        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Exception) {}
                        stopSelf()
                    }
                }
                return START_NOT_STICKY
            }
            ACTION_RESTART -> {
                Bus.resetForStart()
                ensureForeground()
                executor.execute {
                    stopInternal(silent = true)
                    startInternal()
                }
                return START_STICKY
            }
            else -> {
                if (!starting && !running) {
                    starting = true
                    Bus.resetForStart()
                    ensureForeground()
                    executor.execute { startInternal() }
                } else {
                    ensureForeground()
                }
                return START_STICKY
            }
        }
    }

    private fun ensureForeground() {
        try {
            startForeground(NOTIF_ID, buildNotification())
        } catch (e: Exception) {
            Bus.addLog("error", I18n.s(
                "Could not enter foreground mode: ${e.message ?: e.javaClass.simpleName}",
                "无法进入前台服务：${e.message ?: e.javaClass.simpleName}"
            ))
        }
    }

    private fun startInternal() {
        try {
            if (engine == null) engine = ZeldaServerEngine(this, prefs)
            val ok = engine?.start() ?: false
            if (ok) {
                running = true
                starting = false
                acquireLocks()
                startStatsPolling()
                handler.post { updateNotification() }
            } else {
                starting = false
                running = false
                releaseLocks()
                handler.post {
                    try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Exception) {}
                    stopSelf()
                }
            }
        } catch (e: Exception) {
            starting = false
            running = false
            Bus.fail(I18n.s(
                "The service failed to start: ${e.message ?: e.javaClass.simpleName}",
                "启动服务时出现异常：${e.message ?: e.javaClass.simpleName}"
            ))
            Bus.addLog("error", I18n.s(
                "Startup exception: ${e.javaClass.simpleName}: ${e.message}",
                "启动异常：${e.javaClass.simpleName}: ${e.message}"
            ))
            handler.post {
                try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Exception) {}
                stopSelf()
            }
        }
    }

    private fun stopInternal(silent: Boolean = false) {
        running = false
        starting = false
        stopStatsPolling()
        try { engine?.stop() } catch (_: Exception) {}
        engine = null
        releaseLocks()
        if (!silent) Bus.stopped()
    }

    private fun startStatsPolling() {
        handler.removeCallbacks(statsTick)
        handler.postDelayed(statsTick, 1200)
    }

    private fun stopStatsPolling() {
        handler.removeCallbacks(statsTick)
    }

    private fun acquireLocks() {
        if (!prefs.keepAwake) return
        try {
            if (wakeLock == null) {
                val pm = getSystemService(PowerManager::class.java)
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ZeldaNotesOffline:server")
                wakeLock?.setReferenceCounted(false)
            }
            if (wakeLock?.isHeld != true) wakeLock?.acquire()
        } catch (_: Exception) {
        }
        try {
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                @Suppress("DEPRECATION")
                wifiLock = wm?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "ZeldaNotesOffline:wifi")
                wifiLock?.setReferenceCounted(false)
            }
            if (wifiLock?.isHeld != true) wifiLock?.acquire()
        } catch (_: Exception) {
        }
    }

    private fun releaseLocks() {
        try { if (wakeLock?.isHeld == true) wakeLock?.release() } catch (_: Exception) {}
        try { if (wifiLock?.isHeld == true) wifiLock?.release() } catch (_: Exception) {}
    }

    private fun registerNetworkCallback() {
        try {
            val cm = getSystemService(ConnectivityManager::class.java)
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { handler.post { syncNetwork() } }
                override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) { handler.post { syncNetwork() } }
                override fun onLost(network: Network) { handler.post { syncNetwork() } }
            }
            networkCallback = cb
            cm?.registerDefaultNetworkCallback(cb)
        } catch (_: Exception) {
        }
    }

    private fun syncNetwork() {
        val cand = NetInfo.choose(this, prefs)
        if (cand == null) {
            if (Bus.ip != null) Bus.setNetwork(null, null, null)
            else Bus.setNetwork(null, null, null, I18n.s(
                "Not connected to a LAN. Connect to Wi-Fi or turn on the phone hotspot.",
                "未连接局域网，请连接 Wi-Fi 或开启手机热点"
            ))
            return
        }
        if (cand.ip == Bus.ip && cand.iface == Bus.iface) return
        Bus.setNetwork(cand.ip, cand.iface, cand.label)
        if (running) {
            executor.execute { engine?.updateNetwork(cand) }
        }
    }

    private fun buildNotification(): Notification {
        val ci = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val contentPi = PendingIntent.getActivity(this, 1, ci, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stopPi = PendingIntent.getService(this, 2,
            Intent(this, ZeldaServerService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_server)
            .setContentIntent(contentPi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_power), I18n.s("Stop service", "停止服务"), stopPi).build())
        if (starting || Bus.phase == Phase.STARTING) {
            builder.setContentTitle(I18n.s("ZeldaNotesOffline · Starting", "ZeldaNotesOffline · 正在启动"))
                .setContentText("${Bus.progress}% · ${Bus.stepTitle.ifBlank { I18n.s("Preparing…", "正在准备…") }}")
                .setProgress(100, Bus.progress.coerceIn(0, 100), false)
        } else if (running || Bus.phase == Phase.RUNNING) {
            val ip = Bus.ip ?: "—"
            builder.setContentTitle(I18n.s("ZeldaNotesOffline · Service running", "ZeldaNotesOffline · 服务运行中"))
                .setContentText(I18n.s(
                    "Switch DNS: $ip  ·  Panel: http://$ip:6678",
                    "Switch DNS：$ip  ·  面板：http://$ip:6678"
                ))
        } else {
            builder.setContentTitle("ZeldaNotesOffline").setContentText(I18n.s("Local offline server", "本地离线服务"))
        }
        return builder.build()
    }

    private fun updateNotification() {
        try {
            nm.notify(NOTIF_ID, buildNotification())
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        try { Bus.removeListener(busListener) } catch (_: Exception) {}
        stopStatsPolling()
        try { networkCallback?.let { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(it) } } catch (_: Exception) {}
        networkCallback = null
        try { engine?.stop() } catch (_: Exception) {}
        engine = null
        releaseLocks()
        if (Bus.phase == Phase.RUNNING || Bus.phase == Phase.STARTING) Bus.stopped()
        try { executor.shutdownNow() } catch (_: Exception) {}
        super.onDestroy()
    }
}
