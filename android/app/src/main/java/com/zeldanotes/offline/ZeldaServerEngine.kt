package com.zeldanotes.offline

import android.content.Context
import com.zeldanotes.core.DnsEndpoint
import com.zeldanotes.core.GrpcEndpoint
import com.zeldanotes.core.HttpEndpoint
import com.zeldanotes.core.ZeldaCore
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

class ZeldaServerEngine(private val context: Context, private val prefs: Prefs) {
    private val dataDir = File(context.filesDir, "zelda-data")
    private var core: ZeldaCore? = null
    private var grpc: GrpcEndpoint? = null
    private var http: HttpEndpoint? = null
    private var dns: DnsEndpoint? = null
    private var redirectActive = false

    @Volatile var running: Boolean = false
        private set
    @Volatile var ip: String? = null
        private set

    fun start(): Boolean {
        Bus.resetForStart()
        if (!stepRoot()) {
            cleanup()
            return false
        }
        if (!stepPrepare()) {
            cleanup()
            return false
        }
        if (!stepGrpc()) {
            cleanup()
            return false
        }
        if (!stepHttp()) {
            cleanup()
            return false
        }
        if (!stepDnsAndRedirect()) {
            cleanup()
            return false
        }
        if (!stepSelfTest()) {
            cleanup()
            return false
        }
        running = true
        Bus.setProgress(100)
        Bus.ready()
        Bus.addLog("service", I18n.s(
            "Service ready: http://$ip:6678/  ·  gRPC :6677  ·  90DNS :53  ·  connectivity test :80",
            "服务已就绪：http://$ip:6678/  ·  gRPC :6677  ·  90DNS :53  ·  连接测试 :80"
        ))
        return true
    }

    private fun stepRoot(): Boolean {
        val i = 0
        Bus.setProgress(4)
        Bus.addLog("root", I18n.s("Checking root access via su…", "正在通过 su 验证 Root 权限…"))
        val r = RootShell.run("id", 30)
        if (!r.started) {
            return failStep(i, I18n.s(
                "su is not available. Make sure the phone is rooted and Magisk / KernelSU / SuperSU is installed.",
                "找不到可用的 su。请确认手机已 Root，并安装 Magisk / KernelSU / SuperSU。"
            ))
        }
        if (r.timedOut) {
            return failStep(i, I18n.s(
                "The su request timed out. Check the phone screen, allow this app in the Magisk / SuperSU prompt, then try again.",
                "su 请求超时。请查看手机屏幕，在 Magisk / SuperSU 弹窗中允许本应用后重试。"
            ))
        }
        if (!r.output.contains("uid=0")) {
            return failStep(i, I18n.s(
                "Root access was not granted. Allow this app in Magisk / SuperSU and try again; without root the service will not start.",
                "没有取得 Root 权限。请在 Magisk / SuperSU 中允许本应用，然后重试；没有 Root 时服务不会启动。"
            ))
        }
        prefs.rootGrantedOnce = true
        Bus.setRoot(true)
        Bus.done(i, I18n.s("Root access OK (uid=0)", "Root 权限正常（uid=0）"))
        Bus.setProgress(10)
        Bus.addLog("root", I18n.s("Root check passed (uid=0)", "Root 权限检查通过（uid=0）"))
        return true
    }

    private fun stepPrepare(): Boolean {
        val i = 1
        Bus.active(i, I18n.s("Finding the LAN address and data folder…", "正在确定局域网地址与数据目录…"))
        Bus.setProgress(12)
        val cand = NetInfo.choose(context, prefs)
        if (cand == null) {
            Bus.setNetwork(null, null, null)
            return failStep(i, I18n.s(
                "No usable LAN address found. Connect to Wi-Fi, or turn on the phone hotspot and let the Switch join it, then try again.",
                "未找到可用的局域网地址。请先连接 Wi-Fi，或开启手机热点让 Switch 连接后再试。"
            ))
        }
        ip = cand.ip
        Bus.setNetwork(cand.ip, cand.iface, cand.label)
        Bus.addLog("network", I18n.s(
            "Using ${cand.label} (${cand.iface}) · local address ${cand.ip}",
            "使用网络 ${cand.label}（${cand.iface}）· 本机地址 ${cand.ip}"
        ))
        return try {
            dataDir.mkdirs()
            val store = AndroidStore(File(dataDir, "zelda_notes.db"))
            val c = ZeldaCore(
                store, AndroidAssetSource(context, "www"), dataDir, cand.ip, 6678, "http"
            ) { kind, text -> Bus.addLog(kind, text) }
            c.initialize()
            core = c
            Bus.setProgress(20)
            Bus.done(i, I18n.s("Data folder and built-in assets are ready", "数据目录与内置资源已就绪"))
            Bus.setProgress(25)
            true
        } catch (e: Exception) {
            failStep(i, I18n.s(
                "Failed to prepare the data folder: ${e.message ?: e.javaClass.simpleName}",
                "准备数据目录失败：${e.message ?: e.javaClass.simpleName}"
            ))
        }
    }

    private fun stepGrpc(): Boolean {
        val i = 2
        val c = core ?: return failStep(i, I18n.s("Internal error: core is not initialized", "内部错误：核心未初始化"))
        Bus.active(i, I18n.s("Listening for gRPC (h2c) on :6677…", "正在监听 gRPC(h2c) :6677…"))
        Bus.setProgress(28)
        return try {
            val g = GrpcEndpoint(c, 6677) { Bus.addLog("grpc", it) }
            g.start()
            grpc = g
            Bus.setProgress(37)
            Bus.done(i, I18n.s("gRPC is listening on :6677", "gRPC 已监听 :6677"))
            Bus.setProgress(42)
            true
        } catch (e: Exception) {
            failStep(i, I18n.s(
                "gRPC service failed to start: ${e.message ?: e.javaClass.simpleName}",
                "gRPC 服务启动失败：${e.message ?: e.javaClass.simpleName}"
            ))
        }
    }

    private fun stepHttp(): Boolean {
        val i = 3
        val c = core ?: return failStep(i, I18n.s("Internal error: core is not initialized", "内部错误：核心未初始化"))
        Bus.active(i, I18n.s("Listening for the web panel on :6678…", "正在监听 Web 面板 :6678…"))
        Bus.setProgress(46)
        return try {
            val h = HttpEndpoint(c, 6678) { Bus.addLog("http", it) }
            h.start()
            http = h
            Bus.setProgress(53)
            Bus.done(i, I18n.s("Web panel is listening on :6678", "Web 面板已监听 :6678"))
            Bus.setProgress(58)
            true
        } catch (e: Exception) {
            failStep(i, I18n.s(
                "Web panel failed to start: ${e.message ?: e.javaClass.simpleName}",
                "Web 面板启动失败：${e.message ?: e.javaClass.simpleName}"
            ))
        }
    }

    private fun stepDnsAndRedirect(): Boolean {
        val i = 4
        val c = core ?: return failStep(i, I18n.s("Internal error: core is not initialized", "内部错误：核心未初始化"))
        val addr = ip ?: return failStep(i, I18n.s("Internal error: local address is not known", "内部错误：未确定本机地址"))
        Bus.active(i, I18n.s("Starting strict 90DNS and setting up 53 / 80 port forwarding…", "正在启动严格 90DNS，并配置 53 / 80 端口转发…"))
        Bus.setProgress(62)
        return try {
            val d = DnsEndpoint(AndroidAssetSource(context, "dns"), addr, 15553, 15580, "porter.local") { Bus.addLog("dns", it) }
            d.start()
            dns = d
            Bus.setProgress(68)
            val rr = RootShell.applyRedirect(addr)
            if (!rr.ok || !rr.output.contains("ZELDA_REDIRECT_OK")) {
                return failStep(i, iptablesMessage(rr))
            }
            redirectActive = true
            Bus.setProgress(76)
            Bus.done(i, I18n.s("90DNS and 53 / 80 port forwarding are ready", "90DNS 与 53 / 80 端口转发已就绪"))
            Bus.setProgress(80)
            Bus.addLog("root", I18n.s(
                "Port forwarding configured: UDP/TCP 53 → 15553, TCP 80 → 15580 (destination $addr only)",
                "已配置端口转发：UDP/TCP 53 → 15553，TCP 80 → 15580（仅目标 $addr）"
            ))
            true
        } catch (e: Exception) {
            failStep(i, I18n.s(
                "DNS / port forwarding failed to start: ${e.message ?: e.javaClass.simpleName}",
                "DNS / 端口转发启动失败：${e.message ?: e.javaClass.simpleName}"
            ))
        }
    }

    private fun stepSelfTest(): Boolean {
        val i = 5
        val c = core ?: return failStep(i, I18n.s("Internal error: core is not initialized", "内部错误：核心未初始化"))
        val addr = ip ?: return failStep(i, I18n.s("Internal error: local address is not known", "内部错误：未确定本机地址"))
        Bus.active(i, I18n.s("Checking gRPC, Web API and DNS responses…", "正在自检 gRPC、Web API 与 DNS 应答…"))
        Bus.setProgress(84)
        val problems = ArrayList<String>()
        try {
            Socket().use { s ->
                s.connect(InetSocketAddress("127.0.0.1", 6677), 1500)
            }
        } catch (_: Exception) {
            problems.add(I18n.s("gRPC port 6677 is not reachable", "gRPC 6677 无法连接"))
        }
        Bus.setProgress(88)
        try {
            val conn = URL("http://127.0.0.1:6678/api/state").openConnection() as HttpURLConnection
            conn.connectTimeout = 2000
            conn.readTimeout = 2000
            conn.requestMethod = "GET"
            val code = conn.responseCode
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            if (code != 200 || !text.contains("\"started\"")) problems.add(I18n.s("Web API returned an unexpected response", "Web API 返回异常"))
        } catch (_: Exception) {
            problems.add(I18n.s("Web API on 6678 is not reachable", "Web API 6678 无法访问"))
        }
        Bus.setProgress(92)
        try {
            val resp = dnsProbe(15553, "porter.local")
            val ipBytes = InetAddress.getByName(addr).address
            if (resp == null || resp.size < 4 || !resp.copyOfRange(resp.size - 4, resp.size).contentEquals(ipBytes)) {
                problems.add(I18n.s("DNS did not resolve porter.local to $addr", "DNS 未能把 porter.local 解析为 $addr"))
            }
        } catch (_: Exception) {
            problems.add(I18n.s("DNS on 15553 did not answer", "DNS 15553 无法应答"))
        }
        Bus.setProgress(96)
        if (problems.isNotEmpty()) {
            return failStep(i, problems.joinToString(I18n.s("; ", "；")))
        }
        Bus.done(i, I18n.s("All self-tests passed", "全部自检通过"))
        Bus.setProgress(99)
        return true
    }

    private fun dnsProbe(port: Int, name: String): ByteArray? {
        val out = ByteArrayOutputStream()
        fun u16(v: Int) { out.write((v ushr 8) and 0xff); out.write(v and 0xff) }
        u16(0x1234); u16(0x0100); u16(1); u16(0); u16(0); u16(0)
        for (label in name.split('.')) {
            val b = label.toByteArray(Charsets.US_ASCII)
            out.write(b.size); out.write(b)
        }
        out.write(0); u16(1); u16(1)
        val pkt = out.toByteArray()
        val s = DatagramSocket()
        try {
            s.soTimeout = 2000
            s.send(DatagramPacket(pkt, pkt.size, InetAddress.getByName("127.0.0.1"), port))
            val buf = ByteArray(512)
            val p = DatagramPacket(buf, buf.size)
            s.receive(p)
            return p.data.copyOf(p.length)
        } catch (_: Exception) {
            return null
        } finally {
            try { s.close() } catch (_: Exception) {}
        }
    }

    private fun failStep(index: Int, message: String): Boolean {
        Bus.failed(index, message)
        Bus.fail(message)
        Bus.addLog("error", message)
        return false
    }

    private fun iptablesMessage(r: RootShell.Result): String {
        if (!r.started) return I18n.s("Could not run su to configure port forwarding.", "无法执行 su 来配置端口转发。")
        if (r.timedOut) return I18n.s("Port forwarding setup timed out. Please try again.", "配置端口转发超时，请重试。")
        val out = r.output
        val reason = when {
            out.contains("ZELDA_REDIRECT_ERR:create") -> I18n.s("iptables is unavailable, or the kernel does not support NAT REDIRECT", "系统 iptables 不可用，或内核不支持 NAT 重定向")
            out.contains("ZELDA_REDIRECT_ERR:udp53") -> I18n.s("iptables rejected the UDP 53 forward rule", "iptables 拒绝 UDP 53 转发规则")
            out.contains("ZELDA_REDIRECT_ERR:tcp53") -> I18n.s("iptables rejected the TCP 53 forward rule", "iptables 拒绝 TCP 53 转发规则")
            out.contains("ZELDA_REDIRECT_ERR:tcp80") -> I18n.s("iptables rejected the TCP 80 forward rule", "iptables 拒绝 TCP 80 转发规则")
            out.contains("ZELDA_REDIRECT_ERR:jump") -> I18n.s("iptables could not attach the forwarding chain", "iptables 无法挂载端口转发链")
            out.contains("ZELDA_REDIRECT_ERR:verify") -> I18n.s("iptables rule verification failed", "iptables 规则验证失败")
            out.isBlank() -> I18n.s("iptables returned an error (exit ${r.exitCode})", "iptables 返回错误（exit ${r.exitCode}）")
            else -> out.trim().lineSequence().lastOrNull { it.isNotBlank() } ?: I18n.s("iptables returned an error", "iptables 返回错误")
        }
        return I18n.s(
            "Could not configure 53 / 80 port forwarding: $reason. Check that iptables works on this ROM, or use a rooted system that supports NAT REDIRECT.",
            "无法配置 53 / 80 端口转发：$reason。请确认系统 iptables 可用，或更换为支持 NAT 重定向的 Root 系统。"
        )
    }

    private fun cleanup() {
        running = false
        try { dns?.stop() } catch (_: Exception) {}
        try { http?.stop() } catch (_: Exception) {}
        try { grpc?.stop() } catch (_: Exception) {}
        try { core?.shutdown() } catch (_: Exception) {}
        if (redirectActive) {
            try { RootShell.clearRedirect() } catch (_: Exception) {}
            redirectActive = false
        }
        dns = null; http = null; grpc = null; core = null
    }

    fun stop() {
        running = false
        cleanup()
        Bus.addLog("service", I18n.s("Local service stopped; port forwarding rules were cleaned up", "本地服务已停止，端口转发规则已清理"))
    }

    fun updateNetwork(cand: NetCandidate) {
        if (!running) return
        ip = cand.ip
        core?.advertiseHost = cand.ip
        dns?.updateAddress(cand.ip)
        Bus.setNetwork(cand.ip, cand.iface, cand.label)
        val r = RootShell.applyRedirect(cand.ip)
        if (r.ok && r.output.contains("ZELDA_REDIRECT_OK")) {
            Bus.addLog("network", I18n.s(
                "Network changed: ${cand.ip} (${cand.label}); port forwarding and DNS were updated automatically",
                "网络已变化：${cand.ip}（${cand.label}），端口转发与 DNS 已自动更新"
            ))
        } else {
            Bus.addLog("error", I18n.s(
                "Port forwarding update failed after the network changed: ${iptablesMessage(r)}",
                "网络变化后端口转发更新失败：${iptablesMessage(r)}"
            ))
            Bus.setNetwork(cand.ip, cand.iface, cand.label, I18n.s(
                "Port forwarding update failed. Stop and start the service again.",
                "端口转发更新失败，请停止后重新启动服务"
            ))
        }
    }

    fun uiStats(): Map<String, Any?> = core?.uiStats() ?: emptyMap()

    fun dbCounts(): Map<String, Long>? = try { core?.store?.counts() } catch (_: Exception) { null }

    fun resetAllData(): Boolean {
        if (running) return false
        return try {
            if (dataDir.exists()) dataDir.deleteRecursively()
            true
        } catch (_: Exception) {
            false
        }
    }
}
