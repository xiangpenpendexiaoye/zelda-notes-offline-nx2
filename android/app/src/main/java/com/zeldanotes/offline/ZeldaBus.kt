package com.zeldanotes.offline

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CopyOnWriteArraySet

enum class Phase { STOPPED, STARTING, RUNNING, STOPPING, ERROR }

data class StepState(val title: String, val state: Int, val detail: String) // 0 pending, 1 active, 2 done, 3 failed
data class LogItem(val time: Long, val kind: String, val text: String)

/** In-process state shared by the foreground service and the UI. */
object Bus {
    val STEP_PROGRESS = listOf(10, 25, 42, 58, 80, 100)

    fun stepTitle(index: Int): String = when (index) {
        0 -> I18n.s("Check root access", "检查 Root 权限")
        1 -> I18n.s("Prepare data & offline assets", "准备数据与离线资源")
        2 -> I18n.s("Start gRPC service (6677)", "启动 gRPC 服务（6677）")
        3 -> I18n.s("Start web panel (6678)", "启动 Web 面板（6678）")
        4 -> I18n.s("Set up 90DNS & port forwarding (53 / 80)", "配置 90DNS 与端口转发（53 / 80）")
        5 -> I18n.s("Self-test", "服务自检")
        else -> ""
    }

    private fun freshSteps(active: Int = -1): List<StepState> =
        (0..5).map { i ->
            StepState(stepTitle(i), if (i == active) 1 else 0, if (i == active) I18n.s("Verifying su / Magisk…", "正在验证 su / Magisk…") else "")
        }

    @Volatile var phase: Phase = Phase.STOPPED
        private set
    @Volatile var progress: Int = 0
        private set
    @Volatile var stepTitle: String = ""
        private set
    @Volatile var stepDetail: String = ""
        private set
    @Volatile var steps: List<StepState> = freshSteps()
        private set
    @Volatile var error: String? = null
        private set
    @Volatile var ip: String? = null
        private set
    @Volatile var iface: String? = null
        private set
    @Volatile var ifaceLabel: String? = null
        private set
    @Volatile var rootOk: Boolean? = null
        private set
    @Volatile var stats: Map<String, Any?>? = null
        private set
    @Volatile var runningSince: Long = 0L
        private set
    @Volatile var networkNotice: String? = null
        private set

    private val _logs = CopyOnWriteArrayList<LogItem>()
    val logs: List<LogItem> get() = _logs
    private val listeners = CopyOnWriteArraySet<(String) -> Unit>()

    fun addListener(l: (String) -> Unit) { listeners.add(l) }
    fun removeListener(l: (String) -> Unit) { listeners.remove(l) }
    private fun emit(event: String) {
        for (l in listeners) {
            try { l(event) } catch (_: Exception) {}
        }
    }

    @Synchronized
    fun resetForStart() {
        phase = Phase.STARTING
        progress = 2
        error = null
        stats = null
        rootOk = null
        networkNotice = null
        steps = freshSteps(active = 0)
        stepTitle = stepTitle(0)
        stepDetail = I18n.s("Verifying su / Magisk…", "正在验证 su / Magisk…")
        emit("state")
    }

    @Synchronized
    fun active(index: Int, detail: String) {
        steps = steps.mapIndexed { i, s ->
            when {
                i == index -> StepState(s.title, 1, detail)
                i < index && s.state == 0 -> StepState(s.title, 2, s.detail)
                else -> s
            }
        }
        stepTitle = stepTitle(index)
        stepDetail = detail
        emit("state")
    }

    @Synchronized
    fun done(index: Int, detail: String = "") {
        steps = steps.mapIndexed { i, s -> if (i == index) StepState(s.title, 2, detail) else s }
        emit("state")
    }

    @Synchronized
    fun failed(index: Int, detail: String) {
        steps = steps.mapIndexed { i, s -> if (i == index) StepState(s.title, 3, detail) else s }
        stepTitle = stepTitle(index)
        stepDetail = detail
        emit("state")
    }

    @Synchronized
    fun setProgress(value: Int) {
        val v = value.coerceIn(0, 100)
        if (v != progress) {
            progress = v
            emit("progress")
        }
    }

    @Synchronized
    fun setRoot(ok: Boolean?) {
        rootOk = ok
        emit("state")
    }

    @Synchronized
    fun setNetwork(ip: String?, iface: String?, label: String?, notice: String? = null) {
        this.ip = ip
        this.iface = iface
        this.ifaceLabel = label
        this.networkNotice = notice
        emit("state")
    }

    @Synchronized
    fun ready() {
        phase = Phase.RUNNING
        progress = 100
        error = null
        steps = steps.mapIndexed { i, s -> StepState(stepTitle(i), 2, s.detail) }
        stepTitle = I18n.s("Service ready", "服务已就绪")
        stepDetail = ""
        runningSince = System.currentTimeMillis()
        emit("state")
    }

    @Synchronized
    fun fail(message: String) {
        phase = Phase.ERROR
        error = message
        stepTitle = I18n.s("Startup failed", "启动失败")
        stepDetail = message
        emit("state")
    }

    @Synchronized
    fun stopped() {
        phase = Phase.STOPPED
        progress = 0
        error = null
        stats = null
        stepTitle = ""
        stepDetail = ""
        steps = freshSteps()
        runningSince = 0L
        emit("state")
    }

    /** Re-label step titles after the user changes the app language. */
    @Synchronized
    fun relocalize() {
        steps = steps.mapIndexed { i, s -> StepState(stepTitle(i), s.state, s.detail) }
        val active = steps.indexOfFirst { it.state == 1 }
        if (active >= 0) stepTitle = stepTitle(active)
        if (phase == Phase.RUNNING) stepTitle = I18n.s("Service ready", "服务已就绪")
        emit("state")
    }

    fun addLog(kind: String, text: String) {
        if (text.isBlank()) return
        _logs.add(LogItem(System.currentTimeMillis(), kind, text.take(2000)))
        while (_logs.size > 800) {
            try { _logs.removeAt(0) } catch (_: Exception) { break }
        }
        emit("log")
    }

    fun clearLogs() {
        _logs.clear()
        emit("log")
    }

    fun setStats(s: Map<String, Any?>?) {
        stats = s
        emit("stats")
    }

    fun logCategory(kind: String): String {
        val k = kind.lowercase()
        return when {
            k == "error" || k == "http-404" || k == "not answered" -> "error"
            k in setOf("service", "system", "root", "network", "grpc", "http", "dns") -> "system"
            else -> "switch"
        }
    }

    fun kindLabel(kind: String): String = when (kind.lowercase()) {
        "login" -> I18n.s("Login", "登录")
        "map sync" -> I18n.s("Map", "定位")
        "save flags" -> I18n.s("Flags", "存档")
        "app" -> I18n.s("Sync", "同步")
        "rpc" -> "RPC"
        "appconfig" -> I18n.s("Config", "配置")
        "document" -> I18n.s("Doc", "文档")
        "query" -> I18n.s("Query", "查询")
        "upload" -> I18n.s("Upload", "上传")
        "photo" -> I18n.s("Photo", "照片")
        "play report" -> I18n.s("Report", "报告")
        "leaderboard" -> I18n.s("Ranking", "排行")
        "game message" -> I18n.s("Message", "消息")
        "http-404" -> "404"
        "error" -> I18n.s("Error", "错误")
        "service" -> I18n.s("Service", "服务")
        "root" -> "Root"
        "network" -> I18n.s("Network", "网络")
        "grpc" -> "gRPC"
        "http" -> "HTTP"
        "dns" -> "DNS"
        "system" -> I18n.s("System", "系统")
        else -> kind
    }
}
