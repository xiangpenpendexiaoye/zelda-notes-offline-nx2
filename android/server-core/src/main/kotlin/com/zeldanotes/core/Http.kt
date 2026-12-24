package com.zeldanotes.core

import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class HttpRequest(val method: String, val target: String, val headers: Map<String, String>, val body: ByteArray)
data class HttpResponse(val code: Int, val body: ByteArray = ByteArray(0), val contentType: String? = "text/plain",
                        val headers: List<Pair<String, String>> = emptyList())

/** Minimal HTTP/1.1 server used for the web UI/API, Switch connectivity test and uploads. */
class SimpleHttpServer(
    private val port: Int,
    private val name: String,
    private val log: (String) -> Unit = {},
    private val handler: (HttpRequest) -> HttpResponse
) {
    private var serverSocket: ServerSocket? = null
    private var thread: Thread? = null
    private var pool: ExecutorService? = null
    private val running = AtomicBoolean(false)
    @Volatile var boundPort: Int = port
        private set

    @Synchronized
    fun start() {
        if (running.get()) return
        val ss = ServerSocket()
        ss.reuseAddress = true
        ss.bind(InetSocketAddress(InetAddress.getByName("0.0.0.0"), port), 128)
        serverSocket = ss
        boundPort = ss.localPort
        val ex = Executors.newCachedThreadPool { r -> Thread(r, "$name-http").apply { isDaemon = true } }
        pool = ex
        running.set(true)
        thread = Thread({
            while (running.get()) {
                try {
                    val s = ss.accept()
                    ex.execute { handle(s) }
                } catch (e: Exception) {
                    if (running.get()) log("$name accept error: ${e.message}")
                }
            }
        }, "$name-accept").apply { isDaemon = true; start() }
        log("$name listening on 0.0.0.0:$boundPort")
    }

    @Synchronized
    fun stop() {
        running.set(false)
        try { serverSocket?.close() } catch (_: Exception) {}
        serverSocket = null
        try { pool?.shutdownNow() } catch (_: Exception) {}
        pool = null
        try { thread?.interrupt() } catch (_: Exception) {}
        thread = null
        log("$name stopped")
    }

    fun isRunning(): Boolean = running.get()

    private fun handle(socket: Socket) {
        try {
            socket.soTimeout = 20000
            val inp = BufferedInputStream(socket.getInputStream())
            val out = BufferedOutputStream(socket.getOutputStream())
            val first = readLine(inp) ?: return
            if (first.isEmpty()) return
            val parts = first.split(" ")
            if (parts.size < 3) return
            val method = parts[0].uppercase(Locale.US)
            val target = parts[1]
            val headers = LinkedHashMap<String, String>()
            while (true) {
                val line = readLine(inp) ?: break
                if (line.isEmpty()) break
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val k = line.substring(0, idx).trim().lowercase(Locale.US)
                    val v = line.substring(idx + 1).trim()
                    headers[k] = if (headers.containsKey(k) && k == "content-range") v else v
                }
            }
            if (headers["expect"]?.contains("100-continue", true) == true) {
                out.write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray(Charsets.US_ASCII))
                out.flush()
            }
            val body: ByteArray = when {
                headers["transfer-encoding"]?.contains("chunked", true) == true -> readChunked(inp)
                headers["content-length"] != null -> {
                    val n = headers["content-length"]?.trim()?.toLongOrNull() ?: 0L
                    if (n < 0 || n > 256L * 1024 * 1024) throw IllegalArgumentException("bad content length")
                    readN(inp, n.toInt())
                }
                else -> ByteArray(0)
            }
            val req = HttpRequest(method, target, headers, body)
            val resp = try {
                handler(req)
            } catch (e: Exception) {
                log("$name handler error: ${e.javaClass.simpleName}: ${e.message}")
                HttpResponse(500, "Internal Server Error".toByteArray(), "text/plain")
            }
            val reason = when (resp.code) {
                200 -> "OK"; 204 -> "No Content"; 308 -> "Permanent Redirect"; 400 -> "Bad Request"
                404 -> "Not Found"; 500 -> "Internal Server Error"; else -> "OK"
            }
            val sb = StringBuilder()
            sb.append("HTTP/1.1 ${resp.code} $reason\r\n")
            if (resp.contentType != null) sb.append("Content-Type: ${resp.contentType}\r\n")
            for ((k, v) in resp.headers) sb.append("$k: $v\r\n")
            sb.append("Content-Length: ${resp.body.size}\r\n")
            sb.append("Connection: close\r\n\r\n")
            out.write(sb.toString().toByteArray(Charsets.US_ASCII))
            if (method != "HEAD" && resp.code != 204 && resp.body.isNotEmpty()) out.write(resp.body)
            out.flush()
        } catch (_: Exception) {
        } finally {
            try { socket.close() } catch (_: Exception) {}
        }
    }

    private fun readLine(inp: InputStream): String? {
        val buf = ByteArrayOutputStream()
        var prev = -1
        while (true) {
            val c = inp.read()
            if (c < 0) return if (buf.size() == 0) null else buf.toString("ISO-8859-1")
            if (c == '\n'.code) {
                val s = buf.toString("ISO-8859-1")
                return if (s.endsWith("\r")) s.dropLast(1) else s
            }
            buf.write(c)
            prev = c
            if (buf.size() > 65536) throw IllegalArgumentException("line too long")
        }
    }

    private fun readN(inp: InputStream, n: Int): ByteArray {
        val out = ByteArray(n)
        var off = 0
        while (off < n) {
            val r = inp.read(out, off, n - off)
            if (r < 0) throw EOFException("truncated body")
            off += r
        }
        return out
    }

    private fun readChunked(inp: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        while (true) {
            val line = readLine(inp) ?: throw EOFException("truncated chunked body")
            val sizeStr = line.substringBefore(';').trim()
            val n = sizeStr.toIntOrNull(16) ?: throw IllegalArgumentException("bad chunk size")
            if (n == 0) {
                // consume trailers
                while (true) {
                    val t = readLine(inp) ?: break
                    if (t.isEmpty()) break
                }
                break
            }
            out.write(readN(inp, n))
            readLine(inp) // CRLF
        }
        return out.toByteArray()
    }
}

class ZeldaHttpRouter(private val core: ZeldaCore) {
    private val staticTypes = mapOf(
        "html" to "text/html; charset=utf-8", "js" to "application/javascript; charset=utf-8",
        "css" to "text/css; charset=utf-8", "json" to "application/json; charset=utf-8",
        "svg" to "image/svg+xml", "png" to "image/png", "webp" to "image/webp",
        "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "txt" to "text/plain; charset=utf-8",
        "ico" to "image/x-icon"
    )

    fun handle(req: HttpRequest): HttpResponse {
        val path = req.target.substringBefore('?')
        val query = if (req.target.contains('?')) req.target.substringAfter('?') else ""
        return when (req.method) {
            "GET", "HEAD" -> get(req, path, query)
            "POST" -> post(req, path, query)
            "PUT" -> put(req, path, query)
            else -> notFound(req.method, path)
        }
    }

    private fun get(req: HttpRequest, path: String, query: String): HttpResponse {
        try {
            when {
                path == "/" -> return static("index.html", "text/html; charset=utf-8")
                path == "/favicon.ico" -> return HttpResponse(204, ByteArray(0), null)
                path in listOf("/app.js", "/style.css", "/atlas.json") ->
                    return static(path.drop(1), if (path == "/atlas.json") "application/json; charset=utf-8" else (staticTypes[path.substringAfterLast('.').lowercase()] ?: "application/octet-stream"))
                path.startsWith("/atlas/") -> {
                    val rel = path.drop(1)
                    val bytes = core.www.read(rel) ?: return notFound(req.method, path)
                    val ext = rel.substringAfterLast('.', "").lowercase()
                    return HttpResponse(200, bytes, staticTypes[ext] ?: "application/octet-stream", listOf("Cache-Control" to "no-store"))
                }
                path.startsWith("/assets/") -> {
                    val rel = path.drop(1)
                    val bytes = core.www.read(rel) ?: return notFound(req.method, path)
                    val ext = rel.substringAfterLast('.', "").lowercase()
                    return HttpResponse(200, bytes, staticTypes[ext] ?: "application/octet-stream", listOf("Cache-Control" to "no-store"))
                }
                path == "/api/full" -> return json(core.fullSnapshot())
                path == "/api/db" -> return json(core.dbInfo())
                path == "/api/state" -> return json(core.stateSnapshot())
                path.startsWith("/api/uploads/") -> {
                    val id = path.removePrefix("/api/uploads/")
                    val data = core.getUpload(id) ?: return HttpResponse(404)
                    return HttpResponse(200, data, core.mimeForKind(core.fileKind(data)), listOf("Cache-Control" to "no-store"))
                }
                path.startsWith("/api/docfile/") -> {
                    val dpath = percentDecode(path.removePrefix("/api/docfile/"))
                    val data = core.getDocFile(dpath) ?: return HttpResponse(404)
                    if (data.isEmpty()) return HttpResponse(404)
                    return HttpResponse(200, data, core.mimeForKind(core.fileKind(data)), listOf("Cache-Control" to "no-store"))
                }
                path.startsWith("/api/photos/") -> {
                    val id = path.removePrefix("/api/photos/")
                    val data = core.getPhoto(id) ?: return HttpResponse(404)
                    return HttpResponse(200, data, core.mimeForKind(core.fileKind(data)), listOf("Cache-Control" to "no-store"))
                }
                else -> return notFound(req.method, path)
            }
        } catch (e: Exception) {
            core.say("error", "http GET $path: ${e.javaClass.simpleName}: ${e.message}")
            return HttpResponse(500)
        }
    }

    private fun static(name: String, ctype: String): HttpResponse {
        val bytes = core.www.read(name) ?: return HttpResponse(404)
        return HttpResponse(200, bytes, ctype, listOf("Cache-Control" to "no-store"))
    }

    private fun json(obj: Any?): HttpResponse =
        HttpResponse(200, Json.stringify(obj).toByteArray(Charsets.UTF_8), "application/json; charset=utf-8", listOf("Cache-Control" to "no-store"))

    private fun post(req: HttpRequest, path: String, query: String): HttpResponse {
        try {
            if (path.startsWith("/upload/")) return upload(req, path)
            if (path == "/api/collectible-map") {
                try {
                    val j = JSONObject(String(req.body, Charsets.UTF_8).ifEmpty { "{}" })
                    val g = (j.opt("group") ?: j.opt("group_name") ?: "").toString().take(40)
                    val bit = j.optInt("bit", -1)
                    val item = (j.opt("item_id") ?: j.opt("item") ?: "").toString().take(80)
                    val place = (j.opt("place_id") ?: j.opt("place") ?: "").toString().take(40)
                    val src = (j.opt("source") ?: "auto").toString().take(20)
                    val conf = j.optDouble("confidence", 1.0).let { if (it.isNaN()) 1.0 else it }
                    if (g.isEmpty() || bit < 0 || item.isEmpty()) throw IllegalArgumentException("bad group/bit/item")
                    core.addCollectibleMap(g, bit, item, place, src, conf)
                    return HttpResponse(200, "{\"ok\":true}".toByteArray(), "application/json", listOf("Cache-Control" to "no-store"))
                } catch (e: Exception) {
                    return HttpResponse(400, Json.stringify(mapOf("ok" to false, "error" to (e.message ?: "bad request"))).toByteArray(), "application/json",
                        listOf("Cache-Control" to "no-store"))
                }
            }
            if (path == "/api/photos") {
                val q = parseQuery(query)
                val name = (q["name"] ?: "photo.jpg").take(80)
                val id = core.addPhoto(name, req.body)
                return HttpResponse(200, Json.stringify(mapOf("ok" to true, "id" to id)).toByteArray(), "application/json", listOf("Cache-Control" to "no-store"))
            }
            if (path == "/prepo") {
                core.addPrepo(req.headers["x-event-id"] ?: "", req.body)
                return HttpResponse(204, ByteArray(0), null)
            }
            return notFound("POST", req.target)
        } catch (e: Exception) {
            core.say("error", "http POST $path: ${e.javaClass.simpleName}: ${e.message}")
            return HttpResponse(500)
        }
    }

    private fun put(req: HttpRequest, path: String, query: String): HttpResponse {
        return if (path.startsWith("/upload/")) upload(req, path) else notFound("PUT", req.target)
    }

    private fun upload(req: HttpRequest, path: String): HttpResponse {
        val uid = path.substringAfterLast('/').substringBefore('?')
        if (uid.isEmpty()) return HttpResponse(400)
        val r = core.uploadChunk(uid, req.body, req.headers["content-range"])
        return if (r.code == 200) HttpResponse(200, ByteArray(0), null)
        else HttpResponse(308, ByteArray(0), null, if (r.range != null) listOf("Range" to r.range) else emptyList())
    }

    private fun notFound(method: String, path: String): HttpResponse {
        core.say("http-404", "$method $path")
        return HttpResponse(404)
    }

    private fun parseQuery(query: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        if (query.isEmpty()) return out
        for (part in query.split('&')) {
            if (part.isEmpty()) continue
            val k = percentDecode(part.substringBefore('='))
            val v = percentDecode(if (part.contains('=')) part.substringAfter('=') else "")
            if (k !in out) out[k] = v
        }
        return out
    }

    private fun percentDecode(s: String): String {
        return try { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") } catch (_: Exception) { s }
    }
}

class HttpEndpoint(private val core: ZeldaCore, private val port: Int, log: (String) -> Unit = {}) {
    private val server = SimpleHttpServer(port, "web", log) { ZeldaHttpRouter(core).handle(it) }
    fun start() = server.start()
    fun stop() = server.stop()
    fun isRunning(): Boolean = server.isRunning()
    fun boundPort(): Int = server.boundPort
}
