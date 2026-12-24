package com.zeldanotes.core

import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

object DnsRules {
    fun load(assets: AssetSource): Pair<Set<String>, Set<String>> {
        val conf = assets.read("named.conf.options")?.toString(Charsets.UTF_8)
            ?: throw IllegalStateException("missing named.conf.options")
        var clean = conf.replace(Regex("//[^\\n]*"), "")
        clean = clean.replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
        val zones = Regex("zone\\s+\"([^\"]+)\"").findAll(clean).map { norm(it.groupValues[1]) }.toMutableSet()
        zones.remove("90dns.test")
        val settings = JSONObject(assets.read("settings.json")?.toString(Charsets.UTF_8) ?: "{}")
        val testsArr = settings.optJSONArray("test_domains") ?: throw IllegalStateException("missing test_domains")
        val tests = HashSet<String>()
        for (i in 0 until testsArr.length()) tests.add(norm(testsArr.optString(i)))
        if (zones.size < 40 || "nintendo.net" !in zones) {
            throw IllegalStateException("90dns rules look incomplete: ${zones.size} blocked roots")
        }
        return zones to tests
    }

    fun norm(name: String): String = name.trim().lowercase(Locale.US).trimEnd('.')

    fun within(name: String, roots: Set<String>): Boolean = roots.any { name == it || name.endsWith(".$it") }
}

class DnsCore(
    address: String,
    notesHost: String,
    private val blocked: Set<String>,
    private val tests: Set<String>,
    private val log: (String) -> Unit = {}
) {
    @Volatile private var addr4: ByteArray = InetAddress.getByName(address).address
    private val addr6: ByteArray = ByteArray(16)
    private val notesHost: String = DnsRules.norm(notesHost)
    private val seen = ConcurrentHashMap<String, Double>()
    val counts = ConcurrentHashMap<String, Long>()

    init {
        counts["total"] = 0; counts["connectivity"] = 0; counts["notes"] = 0; counts["nxdomain"] = 0
    }

    fun updateAddress(address: String) {
        addr4 = InetAddress.getByName(address).address
    }

    private fun classify(name: String): String = when {
        DnsRules.within(name, tests) -> "connectivity"
        DnsRules.within(name, setOf(notesHost)) -> "notes"
        else -> "nxdomain"
    }

    private fun readName(data: ByteArray, start: Int): Pair<String, Int> {
        val labels = ArrayList<String>()
        var off = start
        while (true) {
            if (off >= data.size) throw IllegalArgumentException("short name")
            val ln = data[off].toInt() and 0xff
            if (ln == 0) { off += 1; break }
            if (ln and 0xC0 != 0) throw IllegalArgumentException("compressed qname not supported")
            if (off + 1 + ln > data.size) throw IllegalArgumentException("short label")
            labels.add(String(data, off + 1, ln, Charsets.ISO_8859_1))
            off += 1 + ln
        }
        return labels.joinToString(".") to off
    }

    fun answer(data: ByteArray): ByteArray? {
        if (data.size < 12) return null
        if (u16(data, 2) and 0x8000 != 0) return null
        if (u16(data, 4) != 1) return null
        val (rawName, off) = try { readName(data, 12) } catch (_: Exception) { return null }
        if (off + 4 > data.size) return null
        val qtype = u16(data, off)
        val qclass = u16(data, off + 2)
        val qend = off + 4
        val name = DnsRules.norm(rawName)
        val kind = classify(name)
        counts.merge("total", 1L, Long::plus)
        counts.merge(kind, 1L, Long::plus)
        val now = nowSec()
        val key = "$name|$qtype|$kind"
        val prev = seen[key]
        if (prev == null || now - prev > 60.0) {
            seen[key] = now
            val t = when (qtype) { 1 -> "A"; 28 -> "AAAA"; else -> qtype.toString() }
            log("$name $t -> $kind")
        }
        var flags = 0x8000 or ((data[2].toInt() and 0x01) shl 8) or 0x0080
        val answers = ArrayList<Pair<Int, ByteArray>>()
        if (kind == "nxdomain") {
            flags = flags or 3
        } else if (qtype == 1) {
            answers.add(1 to addr4.copyOf())
        } else if (qtype == 28) {
            answers.add(28 to addr6.copyOf())
        }
        val out = ByteArrayOutputStreamCompat()
        out.write(u16Bytes(u16(data, 0)))
        out.write(u16Bytes(flags))
        out.write(u16Bytes(1))
        out.write(u16Bytes(answers.size))
        out.write(u16Bytes(0))
        out.write(u16Bytes(0))
        out.write(data, 12, qend - 12)
        for ((atype, rdata) in answers) {
            out.write(byteArrayOf(0xC0.toByte(), 0x0C))
            out.write(u16Bytes(atype))
            out.write(u16Bytes(1))
            out.write(u32Bytes(60))
            out.write(u16Bytes(rdata.size))
            out.write(rdata)
        }
        return out.toByteArray()
    }

    private fun u16(b: ByteArray, o: Int): Int = ((b[o].toInt() and 0xff) shl 8) or (b[o + 1].toInt() and 0xff)
    private fun u16Bytes(v: Int): ByteArray = byteArrayOf(((v ushr 8) and 0xff).toByte(), (v and 0xff).toByte())
    private fun u32Bytes(v: Int): ByteArray = byteArrayOf(((v ushr 24) and 0xff).toByte(), ((v ushr 16) and 0xff).toByte(),
        ((v ushr 8) and 0xff).toByte(), (v and 0xff).toByte())
}

/** Tiny ByteArrayOutputStream alias to keep imports obvious. */
private class ByteArrayOutputStreamCompat {
    private val out = java.io.ByteArrayOutputStream(512)
    fun write(b: ByteArray) = out.write(b)
    fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
    fun toByteArray(): ByteArray = out.toByteArray()
}

class DnsEndpoint(
    private val assets: AssetSource,
    private var address: String,
    private val dnsPort: Int = 15553,
    private val connectivityPort: Int = 15580,
    private val notesHost: String = "porter.local",
    private val log: (String) -> Unit = {}
) {
    private val running = AtomicBoolean(false)
    private var udpSocket: DatagramSocket? = null
    private var tcpServer: ServerSocket? = null
    private var connServer: SimpleHttpServer? = null
    private var pool: java.util.concurrent.ExecutorService? = null
    @Volatile private var dnsCore: DnsCore? = null
    @Volatile var tests: Set<String> = emptySet()
        private set
    @Volatile var blockedCount: Int = 0
        private set

    fun updateAddress(newAddress: String) {
        address = newAddress
        dnsCore?.updateAddress(newAddress)
    }

    fun counts(): Map<String, Long> = dnsCore?.counts?.toMap() ?: emptyMap()

    @Synchronized
    fun start() {
        if (running.get()) return
        val (blocked, tests) = DnsRules.load(assets)
        this.tests = tests
        blockedCount = blocked.size
        val core = DnsCore(address, notesHost, blocked, tests) { msg -> log("[dns] $msg") }
        dnsCore = core
        val ex = Executors.newCachedThreadPool { r -> Thread(r, "zelda-dns").apply { isDaemon = true } }
        pool = ex

        // UDP :15553
        val udp = DatagramSocket(null)
        udp.reuseAddress = true
        udp.bind(InetSocketAddress(InetAddress.getByName("0.0.0.0"), dnsPort))
        udpSocket = udp
        // TCP :15553
        val tcp = ServerSocket()
        tcp.reuseAddress = true
        tcp.bind(InetSocketAddress(InetAddress.getByName("0.0.0.0"), dnsPort), 64)
        tcpServer = tcp

        // connectivity-test HTTP :15580
        val conn = SimpleHttpServer(connectivityPort, "conntest", log) { req -> handleConnTest(req, tests) }
        connServer = conn
        conn.start()

        running.set(true)
        Thread({
            val buf = ByteArray(4096)
            while (running.get()) {
                try {
                    val p = DatagramPacket(buf, buf.size)
                    udp.receive(p)
                    val data = p.data.copyOfRange(p.offset, p.offset + p.length)
                    val resp = try { core.answer(data) } catch (e: Exception) { log("[dns] udp error: ${e.message}"); null }
                    if (resp != null) udp.send(DatagramPacket(resp, resp.size, p.address, p.port))
                } catch (e: Exception) {
                    if (running.get()) log("[dns] udp loop: ${e.message}")
                }
            }
        }, "zelda-dns-udp").apply { isDaemon = true; start() }
        Thread({
            while (running.get()) {
                try {
                    val conn = tcp.accept()
                    ex.execute { handleTcp(conn, core) }
                } catch (e: Exception) {
                    if (running.get()) log("[dns] tcp accept: ${e.message}")
                }
            }
        }, "zelda-dns-tcp").apply { isDaemon = true; start() }
        log("DNS strict 90DNS on 0.0.0.0:$dnsPort (udp+tcp), $blockedCount blocked roots, ${tests.size} test domains, connectivity HTTP $connectivityPort")
    }

    private fun handleTcp(sock: Socket, core: DnsCore) {
        try {
            sock.soTimeout = 5000
            val inp = DataInputStream(BufferedInputStream(sock.getInputStream()))
            val out = DataOutputStream(sock.getOutputStream())
            while (true) {
                val n = try { inp.readUnsignedShort() } catch (_: Exception) { return }
                val body = ByteArray(n)
                inp.readFully(body)
                val resp = core.answer(body) ?: continue
                out.writeShort(resp.size)
                out.write(resp)
                out.flush()
            }
        } catch (_: Exception) {
        } finally {
            try { sock.close() } catch (_: Exception) {}
        }
    }

    private fun handleConnTest(req: HttpRequest, tests: Set<String>): HttpResponse {
        if (req.method != "GET" && req.method != "HEAD") return HttpResponse(404)
        val host = DnsRules.norm((req.headers["host"] ?: "").substringBefore(':'))
        if (!DnsRules.within(host, tests)) return HttpResponse(404, "Not found".toByteArray(), "text/plain")
        return when {
            host == "conntest.nintendowifi.net" -> HttpResponse(200, CONNTEST.toByteArray(), "text/html",
                listOf("X-Organization" to "Nintendo"))
            host == "90dns.test" || host.endsWith(".90dns.test") -> HttpResponse(200,
                "You are successfully connected to local 90DNS.".toByteArray(), "text/html",
                listOf("X-Organization" to "LavaTech"))
            else -> HttpResponse(200, "ok".toByteArray(), "text/plain", listOf("X-Organization" to "Nintendo"))
        }
    }

    @Synchronized
    fun stop() {
        running.set(false)
        try { udpSocket?.close() } catch (_: Exception) {}
        try { tcpServer?.close() } catch (_: Exception) {}
        try { connServer?.stop() } catch (_: Exception) {}
        udpSocket = null; tcpServer = null; connServer = null
        try { pool?.shutdownNow() } catch (_: Exception) {}
        pool = null
        dnsCore = null
        log("DNS stopped")
    }

    fun isRunning(): Boolean = running.get()

    companion object {
        const val CONNTEST = "<!DOCTYPE html PUBLIC \"-//W3C//DTD XHTML 1.0 Transitional//EN\" " +
            "\"http://www.w3.org/TR/xhtml1/DTD/xhtml1-transitional.dtd\"><html><head><title>HTML Page" +
            "</title></head><body bgcolor=\"#FFFFFF\">This is test.html page</body></html>"
    }
}
